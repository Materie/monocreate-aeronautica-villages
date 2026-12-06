package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import java.util.Map;

/** Source-owned optional contents. No source streets/houses/villagers are recursively generated. */
public final class TemplateDetails {
    private static volatile Map<String,CompoundTag> DETAILS=Map.of();
    static void replace(Map<String,CompoundTag> details) {
        var supported=new java.util.HashMap<String,CompoundTag>();
        details.forEach((id,data)->{if(SupportedVillageView.supported(id))supported.put(id,data);});
        DETAILS=Map.copyOf(supported);
    }

    static void preflight(WorldGenLevel level,String template) {
        var data=DETAILS.get(template);if(data==null)return;
        var choices=data.getList("Processors",8);
        for(int i=0;i<choices.size();i++) {
            String id=choices.getString(i);if(!SupportedVillageView.supported(id))continue;
            if(level.registryAccess().registryOrThrow(Registries.PROCESSOR_LIST)
                    .getOptional(ResourceLocation.parse(id)).isEmpty())
                throw new IllegalStateException("Required village processor missing: "+id);
        }
    }

    public static void processors(String template,StructurePlaceSettings settings,WorldGenLevel level,long seed) {
        var data=DETAILS.get(template);if(data==null)return;
        var choices=data.getList("Processors",8);if(choices.isEmpty())return;
        String id=choices.getString(Math.floorMod((int)seed,choices.size()));
        if(!SupportedVillageView.supported(id))return;
        var list=level.registryAccess().registryOrThrow(Registries.PROCESSOR_LIST).getOptional(ResourceLocation.parse(id));
        if(list.isPresent()) list.get().list().forEach(settings::addProcessor);
    }

    static void snapshotAttachments(WorldGenLevel level,WalledLayout.Part part,BlockPos origin,long seed,
                                    Map<BlockPos,net.minecraft.world.level.block.state.BlockState> snapshot) {
        var data=DETAILS.get(part.id());
        // The synthetic pen fallback has entity-only stocking, so no geometry to add.
        if(data!=null)TemplateAttachments.snapshotAttachments(level,part,origin,data,seed,snapshot);
    }

    public static void place(WorldGenLevel level,BoundingBox clip,WalledLayout.Part part,int yOffset,
                             BlockPos origin,long seed) {
        if(localPen(part.id())) {
            stockLocalPen(level,clip,part,origin,seed);
            return;
        }
        var data=DETAILS.get(part.id());
        if(data!=null)TemplateAttachments.place(level,clip,part,origin,data,seed);
    }

    private static boolean localPen(String id) {
        return id.startsWith("monocreate_villages:infill/") && id.endsWith("/pen_4x4");
    }

    private static void stockLocalPen(WorldGenLevel level,BoundingBox clip,WalledLayout.Part part,BlockPos origin,long seed) {
        for(var animal:PenStockingRules.forTemplate(part.id(),seed)) {
            var local=new net.minecraft.world.phys.Vec3(animal.x(),1,animal.z());
            var rotated=StructureTemplate.transform(local,net.minecraft.world.level.block.Mirror.NONE,
                    Rotation.values()[part.turn()],BlockPos.ZERO);
            var world=rotated.add(origin.getX(),origin.getY(),origin.getZ());
            var pos=BlockPos.containing(world);
            // Every animal belongs to exactly one chunk's placement call, even when a pen straddles a boundary.
            if(!clip.isInside(pos))continue;
            var type=switch(animal.species()) {
                case "cow"->net.minecraft.world.entity.EntityType.COW;
                case "pig"->net.minecraft.world.entity.EntityType.PIG;
                case "sheep"->net.minecraft.world.entity.EntityType.SHEEP;
                case "chicken"->net.minecraft.world.entity.EntityType.CHICKEN;
                default->throw new IllegalStateException("Unknown local pen species");
            };
            var mob=type.create(level.getLevel());if(mob==null)continue;
            mob.moveTo(world.x,world.y,world.z,0,0);
            net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(mob,level,level.getCurrentDifficultyAt(pos),
                    net.minecraft.world.entity.MobSpawnType.STRUCTURE,null);
            if(mob.isSpawnCancelled())continue;
            mob.setAge(0);mob.setPersistenceRequired();
            level.addFreshEntityWithPassengers(mob);
        }
    }
    private TemplateDetails() {}
}
