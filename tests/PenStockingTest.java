import local.monocreate.villages.PenStockingRules;
import local.monocreate.villages.BuildingCatalog;
import local.monocreate.villages.DenseVillageLayout;
import local.monocreate.villages.WalledLayout;
import java.util.*;

public final class PenStockingTest {
    public static void main(String[] args) {
        var species=new HashSet<String>();var counts=new HashSet<String>();
        for(int seed=-5000;seed<5000;seed++) {
            var animals=PenStockingRules.plan(seed);
            assert animals.equals(PenStockingRules.plan(seed));
            String kind=animals.get(0).species();species.add(kind);counts.add(kind+":"+animals.size());
            int min=kind.equals("chicken")?4:2;
            assert animals.size()>=min && animals.size()<=min+2;
            assert animals.stream().allMatch(a->a.species().equals(kind));
            var positions=new HashSet<String>();
            for(var animal:animals) {
                assert animal.x()>1 && animal.x()<3 && animal.z()>1 && animal.z()<3;
            assert positions.add(animal.x()+","+animal.z());
            }
        }
        assert species.equals(Set.of("cow","pig","sheep","chicken"));assert counts.size()==12;
        for(int seed=0;seed<100;seed++) {
            var legacy=PenStockingRules.forTemplate("monocreate_villages:infill/pen_4x4",seed);
            assert legacy.size()>=2 && legacy.size()<=4;
            assert legacy.stream().allMatch(a->a.species().equals("pig"));
        }
        for(String theme:List.of("plains","desert","savanna","snowy","taiga")) {
            var fixtures=BuildingCatalog.infillForTheme(theme);assert fixtures.size()==6;
            assert fixtures.stream().allMatch(e->e.id().contains("/authored_v2/"+theme+"/"));
            assert fixtures.stream().filter(e->e.kind().equals("animals")).count()==1;
        }
        var penA=new DenseVillageLayout.Building(new WalledLayout.Part("monocreate_villages:infill/authored_v2/plains/pen_4x4",10,10,0,4,4,4),
                0,new DenseVillageLayout.Cell(11,9),0,"infill",true,"animals");
        var penB=new DenseVillageLayout.Building(new WalledLayout.Part("monocreate_villages:infill/authored_v2/plains/pen_4x4",14,10,0,4,4,4),
                0,new DenseVillageLayout.Cell(15,9),0,"infill",true,"animals");
        for(int offset:List.of(3,4)) {
            var b=new DenseVillageLayout.Building(new WalledLayout.Part(penB.part().id(),10+offset,10,0,4,4,4),
                    0,new DenseVillageLayout.Cell(11+offset,9),0,"infill",true,"animals");
            if(offset==3)assert DenseVillageLayout.shareablePenOverlap(penA.part(),b.part());
            boolean sameSeen=false,differentSeen=false;
            for(int seed=0;seed<100;seed++) {
                var aa=PenStockingRules.plan(PenStockingRules.detailSeed(seed,penA.part()));
                var bb=PenStockingRules.plan(PenStockingRules.detailSeed(seed,b.part()));
                boolean same=aa.get(0).species().equals(bb.get(0).species());
                var merges=DenseVillageLayout.mergeFences(new DenseVillageLayout.Plan(seed,"plains",List.of(penA,b),new long[0]));
                if(same) {
                    sameSeen=true;assert merges.size()==(offset==3?2:4):merges;
                    int min=aa.get(0).species().equals("chicken")?8:4;
                    assert aa.size()+bb.size()>=min && aa.size()+bb.size()<=min+4;
                    assert merges.stream().noneMatch(DenseVillageLayout.FenceMerge::crops);
                } else {differentSeen=true;assert merges.isEmpty();}
            }
            assert sameSeen && differentSeen;
        }
        var gateOverlap=new WalledLayout.Part(penA.part().id(),10,7,0,4,4,4);
        assert !DenseVillageLayout.shareablePenOverlap(penA.part(),gateOverlap):"Gate must not be shared";
        var interiorOverlap=new WalledLayout.Part(penA.part().id(),12,10,0,4,4,4);
        assert !DenseVillageLayout.shareablePenOverlap(penA.part(),interiorOverlap):"Interior must not overlap";
        System.out.println("Local pen stocking passed: 10,000 seeds; 2-4 animals / 4-6 chickens; same-species mergers sum counts, different species keep dividers.");
    }
}
