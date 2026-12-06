package local.monocreate.villages;

import java.util.List;

/** Synthetic plans only. */
public final class SupportedViewTest {
    private static DenseVillageLayout.Building building(String id,int x,int beds) {
        return new DenseVillageLayout.Building(new WalledLayout.Part(id,x,7,0,4,5,6),-1,
                new DenseVillageLayout.Cell(x,9),beds,"home",false,"building");
    }
    public static void main(String[] args) {
        var early=building("minecraft:synthetic",1,3);
        var unsupported=building("ctov:synthetic",10,18);
        var later=building("monocreate_villages:infill/synthetic",20,4);
        long[] paths={7,11};var saved=new DenseVillageLayout.Plan(42,"plains",List.of(early,unsupported,later),paths);
        var view=SupportedVillageView.of(saved);
        assert view.placement().buildings().equals(List.of(early,later));
        assert view.residents().equals(List.of(early.approach(),early.approach(),early.approach()));
        assert view.skipped()==1 && saved.buildings().size()==3 && saved.beds()==25;
        assert view.placement().seed()==42 && java.util.Arrays.equals(view.placement().paths(),saved.paths());
        assert saved.residents().size()==20;
        var capped=new DenseVillageLayout.Plan(0,"plains",List.of(building("ctov:first",1,2),later),paths);
        assert SupportedVillageView.of(capped).residents().size()==4;
        assert !SupportedVillageView.supported("ctov:child") && SupportedVillageView.supported("minecraft:child");
        assert SupportedVillageView.of(view.placement()).skipped()==0;
        assert saved.buildings().get(1)==unsupported;
        try {view.placement().buildings().clear();throw new AssertionError();}
        catch(UnsupportedOperationException expected) {}
        System.out.println("PASS supported view: saved records/paths/seed/order retained, original resident attribution/budget, CTOV policy");
    }
}
