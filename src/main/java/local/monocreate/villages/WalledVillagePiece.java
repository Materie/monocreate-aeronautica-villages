package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.ArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.event.EventHooks;

public final class WalledVillagePiece extends StructurePiece {
    private final int originX, originZ, floorY, approachDrop, southDrop, layoutVersion;
    private final DenseVillageLayout.Plan densePlan;
    private final java.util.List<DenseVillageLayout.FenceMerge> fenceMerges;
    private final boolean safeFences;

    public WalledVillagePiece(int x, int y, int z, int drop, int southDrop, int minBuildHeight,
            DenseVillageLayout.Plan plan) {
        super(VillageWorldgen.PIECE.get(), 0, new BoundingBox(x, Math.max(minBuildHeight, y - WalledLayout.FOUNDATION),
                z + AuthoredPerimeter.MIN_Z, x + 80, y + DenseVillageLayout.CLEARANCE, z + AuthoredPerimeter.MAX_Z));
        originX = x; originZ = z; floorY = y; approachDrop = drop;
        layoutVersion = 7; densePlan=plan; this.southDrop=southDrop;
        fenceMerges=DenseVillageLayout.mergeFences(plan);
        safeFences=true;
    }

    public WalledVillagePiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(VillageWorldgen.PIECE.get(), tag);
        layoutVersion = tag.getInt("LayoutVersion");
        safeFences=tag.getBoolean("SafeFences");
        DenseVillageLayout.wallsFor(layoutVersion);
        originX = tag.getInt("OriginX"); originZ = tag.getInt("OriginZ");
        floorY = tag.getInt("FloorY"); approachDrop = tag.getInt("ApproachDrop");
        southDrop=tag.getInt("SouthDrop");
        densePlan=SavedVillagePlan.readPlan(tag);
        var merges=new ArrayList<DenseVillageLayout.FenceMerge>();var list=tag.getList("FenceMerges",10);
        for(int i=0;i<list.size();i++) {
            var m=list.getCompound(i);merges.add(new DenseVillageLayout.FenceMerge(
                    new DenseVillageLayout.Cell(m.getInt("X"),m.getInt("Z")),m.getBoolean("Crops")));
        }
        fenceMerges=java.util.List.copyOf(merges);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("LayoutVersion", layoutVersion);
        tag.putBoolean("SafeFences",safeFences);
        tag.putInt("OriginX", originX); tag.putInt("OriginZ", originZ);
        tag.putInt("FloorY", floorY); tag.putInt("ApproachDrop", approachDrop);
        if(densePlan!=null) {
            tag.putInt("SouthDrop",southDrop); tag.putLong("PlanSeed",densePlan.seed());
            tag.putString("Theme",densePlan.theme()); tag.putLongArray("Paths",densePlan.paths());
            ListTag list=new ListTag();
            for(var b:densePlan.buildings()) {
                var p=b.part(); CompoundTag item=new CompoundTag();
                item.putString("Template",p.id()); item.putInt("X",p.x());item.putInt("Z",p.z());
                item.putInt("Turn",p.turn());item.putInt("Width",p.width());item.putInt("Height",p.height());
                item.putInt("Depth",p.depth());item.putInt("YOffset",b.yOffset());
                item.putInt("DoorX",b.approach().x());item.putInt("DoorZ",b.approach().z());
                item.putInt("Beds",b.beds());item.putString("Role",b.role());
                item.putBoolean("Infill",b.infill());item.putString("Kind",b.kind());list.add(item);
            }
            tag.put("Buildings",list);
            var merges=new ListTag();
            for(var merge:fenceMerges) {
                var m=new CompoundTag();m.putInt("X",merge.cell().x());m.putInt("Z",merge.cell().z());
                m.putBoolean("Crops",merge.crops());merges.add(m);
            }
            tag.put("FenceMerges",merges);
        }
    }

    /** Do not include the buried foundation in the spawn-protection height. */
    public BoundingBox protectionBounds() {
        return new BoundingBox(originX, floorY, originZ + AuthoredPerimeter.MIN_Z, originX + 80,
                floorY + 28, originZ + AuthoredPerimeter.MAX_Z);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
            RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        var supported=SupportedVillageView.of(densePlan);
        // Resolve ALL required assets and processors, plus the same attachment/fence view,
        // before the first terrain write. The saved plan/reservations/merges stay untouched.
        for(var building:supported.placement().buildings()) preflight(level,building.part());
        for(var wall:DenseVillageLayout.wallsFor(layoutVersion))preflight(level,wall);
        for(var piece:TownSquare.PIECES)preflight(level,piece.part());
        for(var piece:CornerAccess.PIECES)preflight(level,piece.part());
        var plannedFences=PlannedFenceSafety.plan(level,supported.placement(),fenceMerges,layoutVersion);
        // Every write, template and entity is clipped to the chunk currently in FEATURES.
        // This is critical for both normal generation and C2ME's parallel workers.
        int max=80, clearance=DenseVillageLayout.CLEARANCE;
        for (int x = Math.max(originX, clip.minX()); x <= Math.min(originX + max, clip.maxX()); x++) {
            for (int z = Math.max(originZ, clip.minZ()); z <= Math.min(originZ + max, clip.maxZ()); z++) {
                int lx = x - originX, lz = z - originZ;
                for (int y = Math.max(level.getMinBuildHeight(), floorY - WalledLayout.FOUNDATION); y < floorY; y++) {
                    foundation(level, clip, x, y, z,lx<3 || lz<3 || lx>77 || lz>77);
                }
                BlockState surface=(densePlan.road(lx,lz)?Blocks.DIRT_PATH:Blocks.GRASS_BLOCK).defaultBlockState();
                if(lx>=36 && lx<=44 && lz>=36 && lz<=44) {
                    // Non-plantable centre/ring: do not invite a biome tree to root in the
                    // footprint explicitly reserved for the player's future fountain/well.
                    surface=(AuthoredPerimeter.feature(lx,lz)?Blocks.STONE_BRICKS:Blocks.DIRT_PATH).defaultBlockState();
                }
                put(level, clip, x, floorY, z,surface);
                for (int y = floorY + 1; y <= floorY + clearance; y++) {
                    put(level, clip, x, y, z, Blocks.AIR.defaultBlockState());
                }
            }
        }
        ramp(level,clip,39,41,false,approachDrop);
        ramp(level,clip,39,41,true,southDrop);
        {
            for(var b:supported.placement().buildings()) placeTemplate(level,clip,random,b.part(),b.yOffset());
            for(var wall:DenseVillageLayout.wallsFor(layoutVersion)) {
                if(wall.id().endsWith("/gatehouse"))gateFoundation(level,clip,wall);
                placeTemplate(level,clip,random,wall,0);
            }
            for(var piece:TownSquare.PIECES)placeTemplate(level,clip,random,piece.part(),piece.yOffset());
            for(var piece:CornerAccess.PIECES)placeTemplate(level,clip,random,piece.part(),piece.yOffset());
            for(var merge:fenceMerges) {
                int x=merge.cell().x(),z=merge.cell().z();
                BlockPos fence=new BlockPos(originX+x,floorY+1,originZ+z);
                if(!clip.isInside(fence) || !(level.getBlockState(fence).getBlock() instanceof net.minecraft.world.level.block.FenceBlock))continue;
                if(merge.crops()) {
                    putLocal(level,clip,x,0,z,Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE,7));
                    putLocal(level,clip,x,1,z,Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE,7));
                } else putLocal(level,clip,x,1,z,Blocks.AIR.defaultBlockState());
            }
            if(safeFences) {
                PlannedFenceSafety.place(level,clip,new BlockPos(originX,floorY,originZ),plannedFences);
            }
            putLocal(level,clip,AuthoredPerimeter.BELL.x(),1,AuthoredPerimeter.BELL.z(),Blocks.BELL.defaultBlockState());
            for(var resident:supported.residents()) spawn(level,clip,EntityType.VILLAGER,resident.x(),resident.z(),false);
            for(var guard:AuthoredPerimeter.GUARDS) spawnGuard(level,clip,guard.x(),guard.z());
            spawn(level,clip,EntityType.IRON_GOLEM,40,46,false);
        }
    }

    private void ramp(WorldGenLevel level,BoundingBox clip,int minX,int maxX,boolean south,int drop) {
        for (int distance = 1; distance <= 8; distance++) {
            int y = floorY - Math.min(distance,drop), z=originZ+(south?82+distance:-2-distance);
            for (int x = minX; x <= maxX; x++) {
                for (int depth = 0; depth <= WalledLayout.FOUNDATION; depth++) {
                    foundation(level, clip, originX + x, y - depth,z,true);
                }
                if (distance <= drop) {
                    put(level, clip, originX + x, y,z,
                            Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,south?Direction.NORTH:Direction.SOUTH));
                }
                for (int height = 1; height <= 6; height++) {
                    put(level, clip, originX + x, y + height,z, Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private void spawnGuard(WorldGenLevel level,BoundingBox clip,int x,int z) {
        var type=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("guardvillagers:guard"));
        if(type!=null) spawn(level,clip,type,x,z,true);
    }

    public String description() {
        return densePlan.theme()+", "+densePlan.buildings().size()+" pieces ("
                +densePlan.buildings().stream().filter(DenseVillageLayout.Building::infill).count()
                +" infill), "+(densePlan.beds()+4)+" beds";
    }

    private void placeTemplate(WorldGenLevel level, BoundingBox clip, RandomSource random,
            WalledLayout.Part part, int yOffset) {
        if(!SupportedVillageView.supported(part.id()))return;
        var bounds = WalledLayout.bounds(part);
        if (!clip.intersects(originX + bounds.minX(), originZ + bounds.minZ(),
                originX + bounds.maxX(), originZ + bounds.maxZ())) return;
        var id = ResourceLocation.parse(part.id());
        var template = level.getLevel().getStructureManager().get(id)
                .orElseThrow(() -> new IllegalStateException("Required village template missing: " + id));
        var size = template.getSize();
        if (size.getX() != part.width() || size.getY() != part.height() || size.getZ() != part.depth()) {
            throw new IllegalStateException("Village template " + id + " must remain "
                    + part.width() + "x" + part.height() + "x" + part.depth() + "; got " + size);
        }
        boolean authored=part.id().startsWith("monocreate_villages:authored/");
        var settings = new StructurePlaceSettings().setRotation(Rotation.values()[part.turn()])
                .setBoundingBox(clip).setIgnoreEntities(authored).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        if(part.id().startsWith(TownSquare.PREFIX+"lamp_")
                || part.id().equals(AuthoredPerimeter.PREFIX+"gatehouse"))settings.setKnownShape(true);
        long detailSeed=densePlan.seed()^((long)part.x()<<32)^part.z()^part.id().hashCode();
        if(!authored)TemplateDetails.processors(part.id(),settings,level,detailSeed);
        settings.setRandom(RandomSource.create(detailSeed));
        settings.addProcessor(new PortableBlockData())
                .addProcessor(JigsawReplacementProcessor.INSTANCE);
        BlockPos origin = new BlockPos(originX + part.x(), floorY + yOffset, originZ + part.z());
        template.placeInWorld(level, origin, origin, settings, RandomSource.create(detailSeed), 2);
        if(authored && part.id().endsWith("/gatehouse"))GateMechanics.mark(level,clip,origin,part.turn(),layoutVersion);
        else if(!authored)TemplateDetails.place(level,clip,part,yOffset,origin,detailSeed);
    }

    private void preflight(WorldGenLevel level,WalledLayout.Part part) {
        var template=level.getLevel().getStructureManager().get(ResourceLocation.parse(part.id()))
                .orElseThrow(()->new IllegalStateException("Required village template missing: "+part.id()));
        var size=template.getSize();
        if(size.getX()!=part.width() || size.getY()!=part.height() || size.getZ()!=part.depth())
            throw new IllegalStateException("Village template dimensions changed: "+part.id());
        TemplateDetails.preflight(level,part.id());
    }

    private void gateFoundation(WorldGenLevel level,BoundingBox clip,WalledLayout.Part part) {
        for(int x=0;x<15;x++) for(int z=1;z<=5;z++) {
            int[] offset=WalledLayout.rotate(x,z,part.turn());
            int wx=originX+part.x()+offset[0],wz=originZ+part.z()+offset[1];
            for(int y=Math.max(level.getMinBuildHeight(),floorY-16);y<floorY;y++) {
                BlockPos p=new BlockPos(wx,y,wz);
                if(clip.isInside(p) && !level.getBlockState(p).is(Blocks.BEDROCK)) level.setBlock(p,Blocks.STONE_BRICKS.defaultBlockState(),2);
            }
        }
    }

    private void spawn(WorldGenLevel level, BoundingBox clip, EntityType<?> type, int x, int z, boolean guard) {
        BlockPos pos = new BlockPos(originX + x, floorY + 1, originZ + z);
        if (!clip.isInside(pos)) return;
        var entity = type.create(level.getLevel());
        if (!(entity instanceof Mob mob)) return;
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, null);
        mob.setPersistenceRequired();
        if (guard) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            mob.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        }
        level.addFreshEntityWithPassengers(mob);
    }

    private void putLocal(WorldGenLevel level, BoundingBox clip, int x, int y, int z, BlockState state) {
        put(level,clip,originX + x,floorY + y,originZ + z,state);
    }

    private static void put(WorldGenLevel level, BoundingBox clip, int x, int y, int z, BlockState state) {
        BlockPos pos = new BlockPos(x,y,z);
        if (clip.isInside(pos)) level.setBlock(pos,state,2);
    }

    private static void foundation(WorldGenLevel level, BoundingBox clip, int x, int y, int z,boolean stone) {
        BlockPos pos = new BlockPos(x,y,z);
        if (y >= level.getMinBuildHeight() && clip.isInside(pos) && !level.getBlockState(pos).is(Blocks.BEDROCK)) {
            level.setBlock(pos,(stone?Blocks.STONE_BRICKS:Blocks.COBBLESTONE).defaultBlockState(),2);
        }
    }
}
