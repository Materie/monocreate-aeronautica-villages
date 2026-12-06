package local.monocreate.villages;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** Optional integrations must exist in the actual running registries, not just a mod namespace. */
public final class CatalogValidation {
    public static void validate() {
        validateAuthored();
    }

    static boolean compatible(net.minecraft.nbt.CompoundTag root) {
        var palette=root.getList("palette",10);
        for(int i=0;i<palette.size();i++) {
            var state=palette.getCompound(i);var id=ResourceLocation.parse(state.getString("Name"));
            if(!BuiltInRegistries.BLOCK.containsKey(id))return false;
            var properties=state.getCompound("Properties");
            for(String key:properties.getAllKeys()) {
                var property=BuiltInRegistries.BLOCK.get(id).getStateDefinition().getProperty(key);
                if(property==null || property.getValue(properties.getString(key)).isEmpty())return false;
            }
        }
        return compatibleRefs(root,"");
    }

    private static boolean compatibleRefs(net.minecraft.nbt.Tag tag,String key) {
        if(tag instanceof net.minecraft.nbt.CompoundTag compound) {
            for(String name:compound.getAllKeys())if(!compatibleRefs(compound.get(name),name))return false;
        } else if(tag instanceof net.minecraft.nbt.ListTag list) {
            for(var child:list)if(!compatibleRefs(child,key))return false;
        } else if(tag instanceof net.minecraft.nbt.StringTag text && key.equals("id")
                && text.getAsString().contains(":") && !text.getAsString().startsWith("minecraft:")) {
            var id=ResourceLocation.parse(text.getAsString());
            return BuiltInRegistries.ITEM.containsKey(id) || BuiltInRegistries.BLOCK.containsKey(id)
                    || BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id) || BuiltInRegistries.ENTITY_TYPE.containsKey(id);
        }
        return true;
    }

    private static void validateAuthored() {
        var names=new java.util.ArrayList<String>();
        java.util.List.of("gatehouse","wall_high","wall_low","wall_straight","corner").forEach(n->names.add("v1/"+n));
        java.util.List.of("well","lamp_nw","lamp_ne","lamp_sw","lamp_se").forEach(n->names.add("square_v1/"+n));
        java.util.List.of("stairs","rail_north","rail_east","rail_south","rail_west").forEach(n->names.add("access_v1/"+n));
        for(String name:names) {
            try(var in=CatalogValidation.class.getResourceAsStream("/data/monocreate_villages/structure/authored/"+name+".nbt")) {
                if(in==null)throw new IllegalStateException("Authored asset missing: "+name);
                var root=net.minecraft.nbt.NbtIo.readCompressed(in,net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                var palette=root.getList("palette",10);
                for(int i=0;i<palette.size();i++) {
                    var state=palette.getCompound(i);var id=ResourceLocation.parse(state.getString("Name"));
                    if(!BuiltInRegistries.BLOCK.containsKey(id))throw new IllegalStateException("Authored design requires missing block "+id);
                    var properties=state.getCompound("Properties");
                    for(String key:properties.getAllKeys()) {
                        var p=BuiltInRegistries.BLOCK.get(id).getStateDefinition().getProperty(key);
                        if(p==null || p.getValue(properties.getString(key)).isEmpty())
                            throw new IllegalStateException("Authored design has unsupported state: "+id+" "+key);
                    }
                }
                var blocks=root.getList("blocks",10);
                for(int i=0;i<blocks.size();i++) if(blocks.getCompound(i).contains("nbt")) {
                    var id=ResourceLocation.parse(blocks.getCompound(i).getCompound("nbt").getString("id"));
                    if(!BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id))
                        throw new IllegalStateException("Authored design requires missing block entity "+id);
                }
            } catch(java.io.IOException error) {throw new IllegalStateException("Cannot validate authored design",error);}
        }
    }
    private CatalogValidation() {}
}
