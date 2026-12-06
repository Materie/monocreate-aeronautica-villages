package local.monocreate.villages;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Pure ground-level one-way fence crossing check, independent of chunk load order. */
public final class FenceSafety {
    public record Cell(int x,int y,int z) {
        public Cell offset(int dx,int dy,int dz) {return new Cell(x+dx,y+dy,z+dz);}
    }
    public enum Kind { OPEN, STEP, FENCE, BLOCKED }

    public static Set<Cell> raised(Map<Cell,Kind> blocks) {
        var result=new HashSet<Cell>();
        for(var entry:blocks.entrySet()) {
            var p=entry.getKey();
            if(p.y()!=1 || entry.getValue()!=Kind.FENCE || kind(blocks,p.offset(0,1,0))!=Kind.OPEN)continue;
            // Include diagonal approaches: a villager's width can overlap a fence corner.
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++) {
                if(dx==0 && dz==0)continue;
                var step=p.offset(dx,0,dz);
                if(kind(blocks,step)==Kind.STEP && kind(blocks,step.offset(0,1,0))==Kind.OPEN
                        && kind(blocks,step.offset(0,2,0))==Kind.OPEN)result.add(p.offset(0,1,0));
            }
        }
        return Set.copyOf(result);
    }

    private static Kind kind(Map<Cell,Kind> blocks,Cell p) {return blocks.getOrDefault(p,Kind.OPEN);}
    private FenceSafety() {}
}
