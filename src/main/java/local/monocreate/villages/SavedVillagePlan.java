package local.monocreate.villages;

import net.minecraft.nbt.CompoundTag;
import java.util.ArrayList;

/** Unchanged persisted-plan interpretation, separated for offline tests. Local MIT. */
final class SavedVillagePlan {
    static DenseVillageLayout.Plan readPlan(CompoundTag tag) {
        var list=tag.getList("Buildings",10);
        if(list.isEmpty() || list.size()>192) throw new IllegalStateException("Invalid saved village plan");
        var buildings=new ArrayList<DenseVillageLayout.Building>();
        for(int i=0;i<list.size();i++) {
            var b=list.getCompound(i);
            var p=new WalledLayout.Part(b.getString("Template"),b.getInt("X"),b.getInt("Z"),b.getInt("Turn"),
                    b.getInt("Width"),b.getInt("Height"),b.getInt("Depth"));
            buildings.add(new DenseVillageLayout.Building(p,b.getInt("YOffset"),
                    new DenseVillageLayout.Cell(b.getInt("DoorX"),b.getInt("DoorZ")),b.getInt("Beds"),b.getString("Role"),
                    b.getBoolean("Infill"),b.getString("Kind")));
        }
        return new DenseVillageLayout.Plan(tag.getLong("PlanSeed"),tag.getString("Theme"),buildings,tag.getLongArray("Paths"));
    }

    private SavedVillagePlan() {}
}
