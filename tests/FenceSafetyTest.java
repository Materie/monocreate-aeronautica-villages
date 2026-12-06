import local.monocreate.villages.FenceSafety;
import local.monocreate.villages.FenceSafety.Cell;
import local.monocreate.villages.FenceSafety.Kind;
import java.util.HashMap;

public class FenceSafetyTest {
    public static void main(String[] args) {
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++) {
            if(dx==0 && dz==0)continue;
            // x=15/16 straddles a chunk edge; the same plan must handle either order.
            var fence=new Cell(15,1,15);var step=fence.offset(dx,0,dz);
            var map=new HashMap<Cell,Kind>();map.put(fence,Kind.FENCE);
            assert FenceSafety.raised(map).isEmpty():"Flat ground needs no extension";
            map.put(step,Kind.STEP);
            assert FenceSafety.raised(map).equals(java.util.Set.of(fence.offset(0,1,0))):"Open raised approach";
            for(int height=1;height<=2;height++) {
                map.put(step.offset(0,height,0),Kind.BLOCKED);
                assert FenceSafety.raised(map).isEmpty():"Insufficient headroom";
                map.remove(step.offset(0,height,0));
            }
            map.put(fence.offset(0,1,0),Kind.FENCE);
            assert FenceSafety.raised(map).isEmpty():"Already tall fence";
            map.remove(fence.offset(0,1,0));map.put(step,Kind.FENCE);
            assert FenceSafety.raised(map).isEmpty():"Adjacent fence is not a step";
            map.put(step,Kind.BLOCKED);
            assert FenceSafety.raised(map).isEmpty():"Gate/wall is not a step";
        }
        System.out.println("Fence safety checks passed (8 approaches, headroom, tall fences, chunk edges).");
    }
}
