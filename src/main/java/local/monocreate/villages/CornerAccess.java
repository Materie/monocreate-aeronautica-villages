package local.monocreate.villages;

import java.util.ArrayList;
import java.util.List;
import java.util.BitSet;

/** Layout 7: exact five-step NW sample, repeated with its lower end toward the N/S gates. */
public final class CornerAccess {
    public record Piece(WalledLayout.Part part,int yOffset) {}
    public static final String PREFIX="monocreate_villages:authored/access_v1/";
    public static final List<Piece> STAIRS=List.of(
            new Piece(new WalledLayout.Part(PREFIX+"stairs",3,3,0,5,5,1),1),
            new Piece(new WalledLayout.Part(PREFIX+"stairs",77,3,2,5,5,1),1),
            new Piece(new WalledLayout.Part(PREFIX+"stairs",3,77,0,5,5,1),1),
            new Piece(new WalledLayout.Part(PREFIX+"stairs",77,77,2,5,5,1),1));
    public static final List<Piece> PIECES=pieces();
    private static final List<WalledLayout.Rect> ACCESS=List.of(
            new WalledLayout.Rect(3,3,8,5),new WalledLayout.Rect(72,3,77,5),
            new WalledLayout.Rect(3,75,8,77),new WalledLayout.Rect(72,75,77,77));

    private static List<Piece> pieces() {
        var result=new ArrayList<Piece>(STAIRS);
        // Gaps at stair heads and gatehouses are intentional; never rail across an entrance.
        for(int x=5;x<=75;x++)if(x<33 || x>47) {
            result.add(rail("north",x,2));result.add(rail("south",x,78));
        }
        for(int z=4;z<=76;z++) {result.add(rail("west",2,z));result.add(rail("east",78,z));}
        return List.copyOf(result);
    }
    private static Piece rail(String edge,int x,int z) {
        return new Piece(new WalledLayout.Part(PREFIX+"rail_"+edge,x,z,0,1,1,1),6);
    }
    public static boolean reserved(WalledLayout.Rect bounds) {return ACCESS.stream().anyMatch(bounds::overlaps);}
    public static void roads(BitSet paths) {
        for(var r:ACCESS)for(int x=r.minX();x<=r.maxX();x++)for(int z=r.minZ();z<=r.maxZ();z++)paths.set(z*81+x);
        for(var piece:STAIRS) {
            var r=WalledLayout.bounds(piece.part());
            for(int x=r.minX();x<=r.maxX();x++)for(int z=r.minZ();z<=r.maxZ();z++)paths.clear(z*81+x);
        }
    }
    public static void blockWalking(BitSet blocked) {
        for(var piece:STAIRS) {
            var r=WalledLayout.bounds(piece.part());
            for(int x=r.minX();x<=r.maxX();x++)for(int z=r.minZ();z<=r.maxZ();z++)blocked.set(z*81+x);
        }
    }
    public static boolean stairCell(int x,int z) {return STAIRS.stream().map(p->WalledLayout.bounds(p.part())).anyMatch(r->r.contains(x,z));}
    private CornerAccess() {}
}
