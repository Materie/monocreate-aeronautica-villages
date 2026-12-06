package local.monocreate.villages;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Correct connector alignment and non-destructive optional decoration placement, layout 6+. */
final class TemplateAttachments {
    private record Info(BlockState state,CompoundTag nbt) {}
    private record Placement(StructureTemplate template,BlockPos origin,Rotation rotation,boolean animals,long seed) {}
    private static final Map<StructureTemplate,Map<BlockPos,Info>> CACHE=new ConcurrentHashMap<>();

    static void place(WorldGenLevel level,BoundingBox clip,WalledLayout.Part parent,BlockPos origin,
                      CompoundTag data,long seed) {
        apply(level,clip,parent,origin,data,seed,null);
    }

    static void snapshotAttachments(WorldGenLevel level,WalledLayout.Part parent,BlockPos origin,
                                    CompoundTag data,long seed,Map<BlockPos,BlockState> snapshot) {
        apply(level,null,parent,origin,data,seed,snapshot);
    }

    private static void apply(WorldGenLevel level,BoundingBox clip,WalledLayout.Part parent,BlockPos origin,
                              CompoundTag data,long seed,Map<BlockPos,BlockState> snapshot) {
        if(!SupportedVillageView.supported(parent.id()))return;
        var markers=data.getList("Markers",10);if(markers.isEmpty())return;
        var parentTemplate=level.getLevel().getStructureManager().get(ResourceLocation.parse(parent.id()));
        if(parentTemplate.isEmpty())return;
        Map<BlockPos,Info> parentBlocks=null;var siblingBlocks=new HashSet<BlockPos>();
        for(int i=0;i<markers.size();i++) {
            var marker=markers.getCompound(i);var choices=marker.getList("Choices",10);int total=0;
            for(int k=0;k<choices.size();k++)total+=choices.getCompound(k).getInt("Weight");
            if(total<=0)continue;
            var pos=marker.getList("Pos",3);BlockPos local=new BlockPos(pos.getInt(0),pos.getInt(1),pos.getInt(2));
            int roll=RandomSource.create(seed^local.asLong()^i).nextInt(total);CompoundTag chosen=null;
            for(int k=0;k<choices.size();k++) {roll-=choices.getCompound(k).getInt("Weight");if(roll<0){chosen=choices.getCompound(k);break;}}
            if(chosen==null || chosen.getBoolean("Skip") || chosen.getString("Template").isEmpty())continue;
            if(!marker.getBoolean("Animals") && parentBlocks==null)parentBlocks=blocks(parentTemplate.get());
            var selected=resolve(level,parent,origin,parentBlocks==null?Map.of():parentBlocks,siblingBlocks,marker,local,
                    chosen.getString("Template"),seed^i);
            if(selected==null)continue;
            if(snapshot!=null) {
                for(var entry:blocks(selected.template()).entrySet()) {
                    var raw=entry.getValue().state();
                    if(raw.isAir() || raw.is(Blocks.STRUCTURE_BLOCK) || raw.is(Blocks.STRUCTURE_VOID)
                            || (selected.animals() && raw.is(Blocks.JIGSAW)))continue;
                    var p=selected.origin().offset(transform(entry.getKey(),selected.rotation()));
                    snapshot.put(p,finished(entry.getValue()).rotate(selected.rotation()));
                }
                continue;
            }
            var settings=new StructurePlaceSettings().setRotation(selected.rotation()).setBoundingBox(clip)
                    .setIgnoreEntities(false).setFinalizeEntities(false).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                    .setRandom(RandomSource.create(selected.seed()));
            if(selected.animals())settings.addProcessor(new BlockIgnoreProcessor(List.of(Blocks.JIGSAW,Blocks.STRUCTURE_BLOCK,Blocks.STRUCTURE_VOID,Blocks.AIR)));
            else settings.addProcessor(JigsawReplacementProcessor.INSTANCE)
                    .addProcessor(new BlockIgnoreProcessor(List.of(Blocks.STRUCTURE_BLOCK,Blocks.STRUCTURE_VOID,Blocks.AIR,Blocks.CAVE_AIR)));
            selected.template().placeInWorld(level,selected.origin(),selected.origin(),settings,RandomSource.create(selected.seed()),2);
        }
    }

    private static Placement resolve(WorldGenLevel level,WalledLayout.Part parent,BlockPos origin,
            Map<BlockPos,Info> parentBlocks,Set<BlockPos> siblings,CompoundTag marker,BlockPos local,String id,long seed) {
        // Skip a selected unsupported child without rerolling or substituting its entities.
        if(!SupportedVillageView.supported(id))return null;
        boolean animals=marker.getBoolean("Animals");
        var template=level.getLevel().getStructureManager().get(ResourceLocation.parse(id));
        if(template.isEmpty() && animals)template=level.getLevel().getStructureManager().get(ResourceLocation.parse("minecraft:village/common/animals/cows_1"));
        if(template.isEmpty())return null;
        Rotation parentRotation=Rotation.values()[parent.turn()];
        Direction front=Direction.byName(marker.getString("Front"));if(front==null)front=Direction.UP;
        Direction top=Direction.byName(marker.getString("Top"));if(top==null)top=Direction.NORTH;
        front=parentRotation.rotate(front);top=parentRotation.rotate(top);
        BlockPos anchor=origin.offset(transform(local,parentRotation)).relative(front);
        String target=marker.getString("Target");if(target.isEmpty())target="minecraft:bottom";
        var childBlocks=blocks(template.get());
        var connectors=childBlocks.entrySet().stream().filter(e->e.getValue().state().is(Blocks.JIGSAW))
                .sorted(Comparator.comparingLong(e->e.getKey().asLong())).toList();
        for(int delta=0;delta<4;delta++) {
            Rotation turn=Rotation.values()[(parent.turn()+delta)%4];
            for(var connector:connectors) {
                var info=connector.getValue();if(info.nbt()==null || !target.equals(info.nbt().getString("name")))continue;
                if(turn.rotate(JigsawBlock.getFrontFacing(info.state()))!=front.getOpposite())continue;
                if(!marker.getString("Joint").equals("rollable") && turn.rotate(JigsawBlock.getTopFacing(info.state()))!=top)continue;
                BlockPos at=anchor.subtract(transform(connector.getKey(),turn));
                var settings=new StructurePlaceSettings().setRotation(turn);
                if(animals)return new Placement(template.get(),at,turn,true,seed);
                var box=template.get().getBoundingBox(settings,at);var bounds=WalledLayout.bounds(parent);
                int x0=origin.getX()-parent.x(),z0=origin.getZ()-parent.z();
                if(box.minX()<x0+bounds.minX() || box.maxX()>x0+bounds.maxX()
                        || box.minZ()<z0+bounds.minZ() || box.maxZ()>z0+bounds.maxZ()
                        || box.maxY()>origin.getY()+DenseVillageLayout.CLEARANCE-2)continue;
                var proposed=new HashSet<BlockPos>();boolean blocked=false;
                for(var entry:childBlocks.entrySet()) {
                    BlockState state=finished(entry.getValue());
                    if(state.isAir() || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.STRUCTURE_BLOCK))continue;
                    BlockPos world=at.offset(transform(entry.getKey(),turn));
                    BlockPos relative=transform(world.subtract(origin),Rotation.values()[(4-parent.turn())%4]);
                    var existing=parentBlocks.get(relative);BlockState old=existing==null?Blocks.AIR.defaultBlockState():finished(existing);
                    boolean ground=world.getY()<=origin.getY()+local.getY() && soil(old) && soil(state);
                    if(siblings.contains(world) || (!old.isAir() && (!old.canBeReplaced() || !old.getFluidState().isEmpty()) && !ground)) {blocked=true;break;}
                    proposed.add(world);
                }
                if(blocked)continue;
                siblings.addAll(proposed);return new Placement(template.get(),at,turn,false,seed);
            }
        }
        if(animals) {
            // Some third-party pens carry legacy/malformed connector orientation. Entity-only
            // stocking can still align the child's bottom anchor to the pen's ground marker;
            // do not leave an otherwise valid enclosure empty or grow any child blocks.
            BlockPos bottom=connectors.isEmpty()?BlockPos.ZERO:connectors.get(0).getKey();
            for(var c:connectors)if(c.getValue().nbt()!=null && target.equals(c.getValue().nbt().getString("name"))) {bottom=c.getKey();break;}
            return new Placement(template.get(),origin.offset(transform(local,parentRotation))
                    .subtract(transform(bottom,parentRotation)),parentRotation,true,seed);
        }
        return null;
    }

    private static boolean soil(BlockState state) {return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
            || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.PODZOL) || state.is(Blocks.DIRT_PATH);}
    private static BlockPos transform(BlockPos p,Rotation r) {return StructureTemplate.transform(p,Mirror.NONE,r,BlockPos.ZERO);}

    static Map<BlockPos,BlockState> snapshot(StructureTemplate template) {
        var result=new HashMap<BlockPos,BlockState>();
        blocks(template).forEach((p,info)->result.put(p,finished(info)));
        return result;
    }

    private static BlockState finished(Info info) {
        BlockState state=info.state();
        if(info.state().is(Blocks.JIGSAW) && info.nbt()!=null) {
            try {state=BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),info.nbt().getString("final_state"),false).blockState();}
            catch(com.mojang.brigadier.exceptions.CommandSyntaxException ignored) {return Blocks.AIR.defaultBlockState();}
        }
        return state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.STRUCTURE_BLOCK)?Blocks.AIR.defaultBlockState():state;
    }
    private static Map<BlockPos,Info> blocks(StructureTemplate template) {
        return CACHE.computeIfAbsent(template,t->{
            CompoundTag root=t.save(new CompoundTag());var palette=root.getList("palette",10);var result=new HashMap<BlockPos,Info>();
            if(palette.isEmpty() && root.contains("palettes"))palette=root.getList("palettes",9).getList(0);
            var entries=root.getList("blocks",10);
            for(int i=0;i<entries.size();i++) {
                var b=entries.getCompound(i);var p=b.getList("pos",3);
                var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),palette.getCompound(b.getInt("state")));
                result.put(new BlockPos(p.getInt(0),p.getInt(1),p.getInt(2)),new Info(state,b.contains("nbt")?b.getCompound("nbt"):null));
            }
            return Map.copyOf(result);
        });
    }
    static void clear() {CACHE.clear();}
    private TemplateAttachments() {}
}
