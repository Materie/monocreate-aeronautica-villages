package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import java.util.List;

/** Runtime-only processor: preserve machine inventories/settings, not source-world ownership/networks. */
final class PortableBlockData extends BlockIgnoreProcessor {
    PortableBlockData() {super(List.of(Blocks.STRUCTURE_BLOCK));}
    @Override
    public StructureTemplate.StructureBlockInfo processBlock(LevelReader level,BlockPos origin,BlockPos pivot,
            StructureTemplate.StructureBlockInfo original,StructureTemplate.StructureBlockInfo placed,StructurePlaceSettings settings) {
        var result=super.processBlock(level,origin,pivot,original,placed,settings);
        if(result==null || result.nbt()==null)return result;
        String id=result.nbt().getString("id");
        if(!id.startsWith("create:") && !id.startsWith("create_connected:") && !id.startsWith("bits_n_bobs:"))return result;
        var tag=result.nbt().copy();
        // Fluid-tank multiblock controllers use captured absolute positions. Translate them
        // from the source's LastKnownPos, preserving tank contents/size instead of flattening
        // every tank into a new empty single block.
        if(id.equals("create:fluid_tank")) {
            var old=readPosition(tag,"LastKnownPos");var controller=readPosition(tag,"Controller");
            if(old!=null && controller!=null) {
                var captureOrigin=old.subtract(original.pos());
                var relative=controller.subtract(captureOrigin);
                var moved=origin.offset(StructureTemplate.transform(relative,settings.getMirror(),settings.getRotation(),settings.getRotationPivot()));
                writePosition(tag,"Controller",moved);
            }
            if(old!=null)writePosition(tag,"LastKnownPos",result.pos());
        }
        for(String key:List.of("Network","Source","Speed","Owner","LastKnownPos","ConnectedToExtraKinetics",
                "UniqueId","UUID","ConnectedPlayers","ConnectedInventories")) {
            if(key.equals("LastKnownPos") && id.equals("create:fluid_tank"))continue;
            tag.remove(key);
        }
        return new StructureTemplate.StructureBlockInfo(result.pos(),result.state(),tag);
    }

    private static BlockPos readPosition(net.minecraft.nbt.CompoundTag tag,String key) {
        if(tag.contains(key,11)) {var p=tag.getIntArray(key);return p.length==3?new BlockPos(p[0],p[1],p[2]):null;}
        if(tag.contains(key,10)) {
            var p=tag.getCompound(key);if(p.contains("X") && p.contains("Y") && p.contains("Z"))
                return new BlockPos(p.getInt("X"),p.getInt("Y"),p.getInt("Z"));
        }
        return null;
    }

    private static void writePosition(net.minecraft.nbt.CompoundTag tag,String key,BlockPos pos) {
        if(tag.contains(key,11))tag.putIntArray(key,new int[]{pos.getX(),pos.getY(),pos.getZ()});
        else {var p=new net.minecraft.nbt.CompoundTag();p.putInt("X",pos.getX());p.putInt("Y",pos.getY());p.putInt("Z",pos.getZ());tag.put(key,p);}
    }
}
