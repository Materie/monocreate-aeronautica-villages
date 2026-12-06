package local.monocreate.villages;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import com.google.gson.JsonParser;

/** Synthetic data only: no dependency template bodies, world or capture inputs. Local MIT. */
public final class SavedPlanTest {
    public static void main(String[] args) throws Exception {
        var reader=SavedVillagePlan.class.getDeclaredMethod("readPlan",CompoundTag.class);
        reader.setAccessible(true);
        for(int turn=0;turn<4;turn++) {
            var tag=new CompoundTag();tag.putInt("LayoutVersion",7);
            tag.putLong("PlanSeed",Long.MIN_VALUE+turn);tag.putString("Theme","plains");
            long[] paths={Long.MIN_VALUE,1,0,-1};tag.putLongArray("Paths",paths);
            var list=new ListTag();
            for(String id:new String[]{"ctov:synthetic_completion_test","monocreate_villages:infill/pen_4x4",
                    "monocreate_villages:infill/garden_3x3","minecraft:synthetic_completion_test"}) {
                var b=new CompoundTag();b.putString("Template",id);
                b.putInt("X",17);b.putInt("Z",29);b.putInt("Turn",turn);
                b.putInt("Width",4);b.putInt("Height",5);b.putInt("Depth",6);
                b.putInt("YOffset",-3);b.putInt("DoorX",16);b.putInt("DoorZ",28);
                b.putInt("Beds",2);b.putString("Role","home");
                b.putBoolean("Infill",id.contains(":infill/"));b.putString("Kind","animals");list.add(b);
            }
            tag.put("Buildings",list);
            var plan=(DenseVillageLayout.Plan)reader.invoke(null,tag);
            assert plan.seed()==Long.MIN_VALUE+turn && plan.theme().equals("plains");
            assert Arrays.equals(plan.paths(),paths) && plan.beds()==8;
            for(int i=0;i<list.size();i++) {
                var b=plan.buildings().get(i);var p=b.part();
                assert p.id().equals(list.getCompound(i).getString("Template"));
                assert p.x()==17 && p.z()==29 && p.turn()==turn;
                assert p.width()==4 && p.height()==5 && p.depth()==6;
                assert b.yOffset()==-3 && b.approach().equals(new DenseVillageLayout.Cell(16,28));
                assert b.beds()==2 && b.role().equals("home") && b.kind().equals("animals");
                assert b.infill()==list.getCompound(i).getBoolean("Infill");
            }
            // The saved plan is interpreted directly; it is not passed to new-plan CTOV filtering.
            assert plan.buildings().get(0).part().id().startsWith("ctov:");
            assert plan.road(63,0) && plan.road(64,0) && !plan.road(-1,0);
            paths[0]=0;assert plan.road(63,0); // defensive copy
        }
        for(int version:new int[]{0,1,2,3,4,5,6,8}) {
            try {DenseVillageLayout.wallsFor(version);throw new AssertionError("Accepted "+version);}
            catch(IllegalArgumentException expected) {}
        }
        assert DenseVillageLayout.wallsFor(7)==AuthoredPerimeter.WALLS;
        var ctov=new BuildingCatalog.Entry("ctov:synthetic","plains","home",4,5,6,1,1,0,"north",2,0);
        var local=new BuildingCatalog.Entry("local:synthetic","plains","home",4,5,6,1,1,0,"north",2,0);
        var all=List.of(ctov,local);
        assert BuildingCatalog.forNewPlans(all).equals(List.of(local));
        assert all.equals(List.of(ctov,local));
        for(int size:new int[]{0,193}) {
            var tag=new CompoundTag();var list=new ListTag();
            for(int i=0;i<size;i++)list.add(new CompoundTag());tag.put("Buildings",list);
            try {reader.invoke(null,tag);throw new AssertionError("Accepted invalid plan");}
            catch(InvocationTargetException expected) {assert expected.getCause() instanceof IllegalStateException;}
        }
        checkRuntimeMetadata();
        System.out.println("Saved-plan reader: four rotations, CTOV and old infill IDs, fields/paths/seed retained; unsupported layouts/sizes rejected. Synthetic metadata construction tested; CTOV publication rejected and new-plan exclusion passed.");
    }

    private static void checkRuntimeMetadata() throws Exception {
        var markerType=Class.forName("local.monocreate.villages.RuntimeBuildingDiscovery$Marker");
        var markerCtor=markerType.getDeclaredConstructors()[0];markerCtor.setAccessible(true);
        var empty=markerCtor.newInstance(new int[]{1,2,3},"ctov:synthetic/deco_empty","north_up","aligned","local:target");
        var tree=markerCtor.newInstance(new int[]{4,5,6},"ctov:synthetic/tree","east_up","rollable","local:target");
        var surveyType=Class.forName("local.monocreate.villages.RuntimeBuildingDiscovery$Survey");
        var surveyCtor=surveyType.getDeclaredConstructors()[0];surveyCtor.setAccessible(true);
        var survey=surveyCtor.newInstance("ctov:synthetic_completion_test",new int[]{5,5,5},0,List.of(),Set.of(),Set.of(),
                Set.of("ctov"),List.of(),List.of(),List.of(),List.of(),List.of(empty,tree),null);
        var emptyPool=JsonParser.parseString("{\"elements\":[{\"weight\":3,\"element\":{}}]}").getAsJsonObject();
        var treePool=JsonParser.parseString("{\"elements\":[{\"weight\":2,\"element\":{\"location\":\"ctov:synthetic_attachment\"}}]}").getAsJsonObject();
        var details=RuntimeBuildingDiscovery.class.getDeclaredMethod("details",surveyType,Map.class,java.util.SortedSet.class);
        details.setAccessible(true);
        var data=(CompoundTag)details.invoke(null,survey,Map.of("ctov:synthetic/deco_empty",emptyPool,
                "ctov:synthetic/tree",treePool),new TreeSet<>(Set.of("ctov:synthetic_processor")));
        var markers=data.getList("Markers",10);assert markers.size()==2;
        // Empty choices must stay in order: layout-7 attachment randomness uses marker index.
        assert markers.getCompound(0).getList("Choices",10).getCompound(0).getBoolean("Skip");
        var second=markers.getCompound(1);
        assert second.getList("Pos",3).getInt(0)==4 && second.getString("Front").equals("east");
        assert second.getString("Top").equals("up") && second.getString("Joint").equals("rollable");
        assert second.getString("Target").equals("local:target");
        assert second.getList("Choices",10).getCompound(0).getString("Template").equals("ctov:synthetic_attachment");
        assert second.getList("Choices",10).getCompound(0).getInt("Weight")==2;
        assert data.getList("Processors",8).getString(0).equals("ctov:synthetic_processor");
        TemplateDetails.replace(Map.of("ctov:synthetic_completion_test",data));
        var field=TemplateDetails.class.getDeclaredField("DETAILS");field.setAccessible(true);
        assert !((Map<?,?>)field.get(null)).containsKey("ctov:synthetic_completion_test");
        assert RuntimeBuildingDiscovery.discover(Map.of("ctov:ignored",new CompoundTag()),Map.of()).details().isEmpty();
    }
}
