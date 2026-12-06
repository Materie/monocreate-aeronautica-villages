package local.monocreate.villages;

import java.util.ArrayList;
import java.util.List;

/** Layout 5. The captured design faces +Z; its wall sockets are local Z=1..3. */
public final class AuthoredPerimeter {
    public static final int MIN_Z=-10, MAX_Z=90;
    public static final String PREFIX="monocreate_villages:authored/v1/";
    public static final List<WalledLayout.Part> WALLS=walls();
    public static final List<DenseVillageLayout.Cell> GUARDS=List.of(
            new DenseVillageLayout.Cell(39,7),new DenseVillageLayout.Cell(41,7),
            new DenseVillageLayout.Cell(39,73),new DenseVillageLayout.Cell(41,73),
            new DenseVillageLayout.Cell(35,40),new DenseVillageLayout.Cell(45,40));
    public static final DenseVillageLayout.Cell BELL=new DenseVillageLayout.Cell(35,43);

    private static List<WalledLayout.Part> walls() {
        List<WalledLayout.Part> p=new ArrayList<>();
        run(p,77,2,2,30);run(p,32,2,2,30);
        p.add(new WalledLayout.Part(PREFIX+"gatehouse",47,3,2,15,14,7));
        run(p,78,77,3,75);
        run(p,3,78,0,30);run(p,48,78,0,30);
        p.add(new WalledLayout.Part(PREFIX+"gatehouse",33,77,0,15,14,7));
        run(p,2,3,1,75);
        p.add(new WalledLayout.Part(PREFIX+"corner",2,0,1,3,8,3));
        p.add(new WalledLayout.Part(PREFIX+"corner",80,2,2,3,8,3));
        p.add(new WalledLayout.Part(PREFIX+"corner",78,80,3,3,8,3));
        p.add(new WalledLayout.Part(PREFIX+"corner",0,78,0,3,8,3));
        return List.copyOf(p);
    }

    private static void run(List<WalledLayout.Part> parts,int x,int z,int turn,int remaining) {
        int[] step=WalledLayout.rotate(1,0,turn);
        while(remaining>0) {
            boolean high=((x+z)&1)==0;
            int length=high && remaining>=8?8:1;
            parts.add(new WalledLayout.Part(PREFIX+(length==8?"wall_straight":high?"wall_high":"wall_low"),
                    x,z,turn,length,8,3));
            x+=step[0]*length;z+=step[1]*length;remaining-=length;
        }
    }

    public static boolean reserved(WalledLayout.Rect r) {
        return TownSquare.reserved(r) || CornerAccess.reserved(r);
    }

    public static boolean feature(int x,int z) { return x>=38 && x<=42 && z>=38 && z<=42; }
    private AuthoredPerimeter() {}
}
