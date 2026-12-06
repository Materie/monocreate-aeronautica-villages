package local.monocreate.villages;

import com.simibubi.create.content.contraptions.bearing.WindmillBearingBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Gate assembly is a server-tick operation AFTER all its chunks load, never a worldgen-worker operation. */
public final class GateMechanics {
    private static final String MARKER="monocreate_authored_gate";
    private record Task(ServerLevel level,BlockPos origin,int turn,BlockPos bearing) {}
    private record Key(ServerLevel level,BlockPos bearing) {}
    private record Scan(ServerLevel level,net.minecraft.world.level.ChunkPos chunk) {}
    private record ScanEvent(Scan scan,java.lang.ref.WeakReference<LevelChunk> chunk,boolean loaded) {}
    private static final int SCAN_EVENTS_PER_TICK=256, SCANS_PER_TICK=32;
    private static final ConcurrentLinkedQueue<Task> INCOMING=new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<ScanEvent> LOADS=new ConcurrentLinkedQueue<>();
    private final Map<Key,Task> pending=new HashMap<>();
    private final GateScanQueue<Scan,LevelChunk> scans=new GateScanQueue<>();
    private long ticks;

    public GateMechanics() {
        NeoForge.EVENT_BUS.addListener(this::loaded);
        NeoForge.EVENT_BUS.addListener(this::unloaded);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::stopped);
    }

    private static BlockPos at(BlockPos origin,int turn,int x,int y,int z) {
        return origin.offset(StructureTemplate.transform(new BlockPos(x,y,z),Mirror.NONE,Rotation.values()[turn],BlockPos.ZERO));
    }

    public static void mark(WorldGenLevel level,BoundingBox clip,BlockPos origin,int turn,int version) {
        BlockPos bearing=at(origin,turn,7,10,1);
        if(!clip.isInside(bearing))return;
        var be=level.getBlockEntity(bearing);
        if(be==null) {
            // Some LOD-only WorldGenLevel implementations deliberately do not materialize BEs.
            // Real chunk generation/explicit previews will create the persistent bearing marker.
            if(level instanceof ServerLevel)throw new IllegalStateException("Authored gate bearing missing at "+bearing);
            return;
        }
        CompoundTag marker=new CompoundTag();
        marker.putInt("X",origin.getX());marker.putInt("Y",origin.getY());marker.putInt("Z",origin.getZ());
        marker.putInt("Turn",turn);marker.putBoolean("Done",false);
        marker.putInt("Version",version);marker.putBoolean("FixturesDone",version<7);
        be.getPersistentData().put(MARKER,marker);
        if(level instanceof ServerLevel)be.setChanged();
        else level.getChunk(bearing.getX()>>4,bearing.getZ()>>4).setUnsaved(true);
        INCOMING.add(new Task(level.getLevel(),origin,turn,bearing));
    }

    private void loaded(ChunkEvent.Load event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk))return;
        LOADS.add(new ScanEvent(new Scan(level,chunk.getPos()),new java.lang.ref.WeakReference<>(chunk),true));
    }

    private void unloaded(ChunkEvent.Unload event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk))return;
        LOADS.add(new ScanEvent(new Scan(level,chunk.getPos()),new java.lang.ref.WeakReference<>(chunk),false));
    }

    private void tick(ServerTickEvent.Post event) {
        for(int i=0;i<SCAN_EVENTS_PER_TICK;i++) {
            var load=LOADS.poll();if(load==null)break;
            if(load.scan().level().getServer()!=event.getServer())continue;
            var chunk=load.chunk().get();if(chunk==null)continue;
            if(load.loaded())scans.loaded(load.scan(),chunk,ticks);
            else scans.unloaded(load.scan(),chunk);
        }
        // Pending packed block-entity NBT may not have been promoted when ChunkEvent.Load
        // fires. Materialize only an already-FULL local chunk, on the server thread.
        // C2ME can fire Load before publishing the visible holder. Keep the work, but
        // back off (20..1200 ticks); never sweep the sleeping backlog every tick.
        scans.runDue(ticks,SCANS_PER_TICK,(scan,expected)-> {
            var chunk=scan.level().getChunkSource().getChunkNow(scan.chunk().x,scan.chunk().z);
            if(chunk!=expected)return false;
            for(var pos:java.util.List.copyOf(chunk.getBlockEntitiesPos())) {
                var block=chunk.getBlockState(pos).getBlock();
                if(!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString().equals("create:windmill_bearing"))continue;
                var be=chunk.getBlockEntity(pos);if(be==null)continue;
                var data=be.getPersistentData();if(!data.contains(MARKER))continue;
                var marker=data.getCompound(MARKER);if(marker.getBoolean("Done") && marker.getBoolean("FenceDone")
                        && (marker.getInt("Version")<7 || marker.getBoolean("FixturesDone")))continue;
                INCOMING.add(new Task(scan.level(),new BlockPos(marker.getInt("X"),marker.getInt("Y"),marker.getInt("Z")),
                        marker.getInt("Turn"),be.getBlockPos()));
            }
            return true;
        });
        Task incoming;
        while((incoming=INCOMING.poll())!=null) if(incoming.level().getServer()==event.getServer())
            pending.put(new Key(incoming.level(),incoming.bearing()),incoming);
        if(++ticks%20!=0)return;
        var iterator=pending.entrySet().iterator();
        while(iterator.hasNext()) {
            var task=iterator.next().getValue();var level=task.level();
            var settings=new StructurePlaceSettings().setRotation(Rotation.values()[task.turn()]);
            var template=level.getStructureManager().get(net.minecraft.resources.ResourceLocation.parse(AuthoredPerimeter.PREFIX+"gatehouse"));
            if(template.isEmpty())continue;
            var box=template.get().getBoundingBox(settings,task.origin());boolean loaded=true;
            for(int x=box.minX()>>4;x<=box.maxX()>>4;x++) for(int z=box.minZ()>>4;z<=box.maxZ()>>4;z++)
                if(level.getChunkSource().getChunkNow(x,z)==null)loaded=false;
            if(!loaded)continue;
            var be=level.getBlockEntity(task.bearing());
            if(!(be instanceof WindmillBearingBlockEntity bearing)) {iterator.remove();continue;}
            if(!be.getPersistentData().contains(MARKER)) {iterator.remove();continue;}
            var marker=be.getPersistentData().getCompound(MARKER);
            if(marker.getInt("X")!=task.origin().getX() || marker.getInt("Y")!=task.origin().getY()
                    || marker.getInt("Z")!=task.origin().getZ() || marker.getInt("Turn")!=task.turn()) {
                iterator.remove();continue;
            }
            if(!marker.getBoolean("FenceDone") && refreshFences(task)) {
                marker.putBoolean("FenceDone",true);be.setChanged();
            }
            boolean fixtures=marker.getInt("Version")<7 || marker.getBoolean("FixturesDone");
            if(!fixtures && restoreSquareLights(task)) {marker.putBoolean("FixturesDone",true);be.setChanged();fixtures=true;}
            if(marker.getBoolean("Done")) {
                if(fixtures && (marker.getBoolean("FenceDone") || refreshFences(task))) {
                    marker.putBoolean("FenceDone",true);be.setChanged();iterator.remove();
                }
                continue;
            }
            // Recreate glue with a fresh entity identity and a ROTATED world-space AABB.
            BlockPos a=at(task.origin(),task.turn(),5,1,3),b=at(task.origin(),task.turn(),9,4,3);
            AABB glueBox=new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                    Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);
            String tag="monocreate_gate_"+task.bearing().asLong();
            if(level.getEntitiesOfClass(SuperGlueEntity.class,glueBox.inflate(0.2),e->e.getTags().contains(tag)).isEmpty()) {
                var glue=new SuperGlueEntity(level,glueBox);glue.addTag(tag);level.addFreshEntity(glue);
            }
            try {
                if(!bearing.isRunning())bearing.assemble();
                if(bearing.isRunning()) {
                    bearing.updateGeneratedRotation();
                    marker.putBoolean("Done",true);be.setChanged();
                } else if(marker.getInt("Attempts")==0) {
                    org.slf4j.LoggerFactory.getLogger("monocreate_villages").warn(
                            "Authored gate windmill awaiting assembly at {}: {}",task.bearing(),bearing.getLastAssemblyException());
                }
                marker.putInt("Attempts",marker.getInt("Attempts")+1);
                be.setChanged();
                // Failed/pending markers remain on the BE and retry on a future chunk reload.
                if(marker.getBoolean("Done") && fixtures && (marker.getBoolean("FenceDone") || refreshFences(task))) {
                    marker.putBoolean("FenceDone",true);be.setChanged();iterator.remove();
                } else if(marker.getInt("Attempts")>=10 && !marker.getBoolean("Done"))iterator.remove();
            } catch(RuntimeException error) {
                org.slf4j.LoggerFactory.getLogger("monocreate_villages").error("Gate initialization failed at {}",task.bearing(),error);
                iterator.remove();
            }
        }
    }
    private boolean refreshFences(Task task) {
        int x0=task.origin().getX()-(task.turn()==2?47:33),z0=task.origin().getZ()-(task.turn()==2?3:77);
        var level=task.level();
        for(int x=x0>>4;x<=(x0+80)>>4;x++)for(int z=z0>>4;z<=(z0+80)>>4;z++)
            if(level.getChunkSource().getChunkNow(x,z)==null)return false;
        int y=task.origin().getY()+1;
        for(int x=x0;x<=x0+80;x++)for(int z=z0;z<=z0+80;z++) {
            var pos=new BlockPos(x,y,z);var state=level.getBlockState(pos);
            if(!state.is(net.minecraft.world.level.block.Blocks.OAK_FENCE))continue;
            var updated=net.minecraft.world.level.block.Block.updateFromNeighbourShapes(state,level,pos);
            if(updated!=state)level.setBlock(pos,updated,3);
        }
        return true;
    }
    private boolean restoreSquareLights(Task task) {
        int x0=task.origin().getX()-(task.turn()==2?47:33),z0=task.origin().getZ()-(task.turn()==2?3:77);
        var level=task.level();
        var lantern=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.parse("amendments:wall_lantern"));
        var gate=level.getStructureManager().get(net.minecraft.resources.ResourceLocation.parse(AuthoredPerimeter.PREFIX+"gatehouse"));
        if(gate.isPresent())for(var info:gate.get().filterBlocks(task.origin(),
                new StructurePlaceSettings().setRotation(Rotation.values()[task.turn()]),lantern))restoreLantern(level,info);
        for(int x=(x0+34)>>4;x<=(x0+46)>>4;x++)for(int z=(z0+34)>>4;z<=(z0+46)>>4;z++)
            if(level.getChunkSource().getChunkNow(x,z)==null)return false;
        for(var piece:TownSquare.PIECES) {
            if(!piece.part().id().contains("/lamp_"))continue;
            BlockPos origin=new BlockPos(x0+piece.part().x(),task.origin().getY()+piece.yOffset(),z0+piece.part().z());
            boolean pole=true;
            for(int y=0;y<4;y++)if(!level.getBlockState(origin.offset(1,y,1)).is(net.minecraft.world.level.block.Blocks.OAK_FENCE))pole=false;
            // Respect an edited/replaced pole or occupied lantern slot. This is a once-only
            // generation finish, not a perpetual fixture-repair system.
            if(!pole)continue;
            var template=level.getStructureManager().get(net.minecraft.resources.ResourceLocation.parse(piece.part().id()));
            if(template.isEmpty())continue;
            for(var info:template.get().filterBlocks(origin,new StructurePlaceSettings(),lantern)) {
                restoreLantern(level,info);
            }
        }
        return true;
    }
    private void restoreLantern(ServerLevel level,StructureTemplate.StructureBlockInfo info) {
        if(!level.getBlockState(info.pos()).isAir() || !info.state().canSurvive(level,info.pos()))return;
        level.setBlock(info.pos(),info.state(),2);
        var blockEntity=level.getBlockEntity(info.pos());
        if(blockEntity!=null && info.nbt()!=null) {
            var nbt=info.nbt().copy();nbt.putInt("x",info.pos().getX());nbt.putInt("y",info.pos().getY());nbt.putInt("z",info.pos().getZ());
            blockEntity.loadWithComponents(nbt,level.registryAccess());blockEntity.setChanged();
        }
    }
    private void stopped(ServerStoppedEvent event) {pending.clear();scans.clear();INCOMING.clear();LOADS.clear();TemplateAttachments.clear();ticks=0;}
}
