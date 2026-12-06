package local.monocreate.villages;

import java.util.List;

/** Exact user-built square, placed using template-local coordinates. */
public final class TownSquare {
    public record Piece(WalledLayout.Part part,int yOffset) {}
    public static final String PREFIX="monocreate_villages:authored/square_v1/";
    public static final List<Piece> PIECES=List.of(
            new Piece(new WalledLayout.Part(PREFIX+"well",38,38,0,5,10,5),-4),
            new Piece(new WalledLayout.Part(PREFIX+"lamp_nw",34,34,0,3,4,3),1),
            new Piece(new WalledLayout.Part(PREFIX+"lamp_ne",44,34,0,3,4,3),1),
            new Piece(new WalledLayout.Part(PREFIX+"lamp_sw",34,44,0,3,4,3),1),
            new Piece(new WalledLayout.Part(PREFIX+"lamp_se",44,44,0,3,4,3),1));
    // Sparse lamps have only a pole and two inward-facing lantern projections, not a solid
    // 3x3 cube. Reserve those actual columns without claiming neighbouring prefab details.
    public static final List<DenseVillageLayout.Cell> LAMP_COLUMNS=List.of(
            new DenseVillageLayout.Cell(35,35),new DenseVillageLayout.Cell(35,36),new DenseVillageLayout.Cell(36,35),
            new DenseVillageLayout.Cell(45,35),new DenseVillageLayout.Cell(44,35),new DenseVillageLayout.Cell(45,36),
            new DenseVillageLayout.Cell(35,45),new DenseVillageLayout.Cell(35,44),new DenseVillageLayout.Cell(36,45),
            new DenseVillageLayout.Cell(45,45),new DenseVillageLayout.Cell(44,45),new DenseVillageLayout.Cell(45,44));
    public static boolean reserved(WalledLayout.Rect r) {
        return r.overlaps(new WalledLayout.Rect(36,36,44,44))
                || r.contains(AuthoredPerimeter.BELL.x(),AuthoredPerimeter.BELL.z())
                || LAMP_COLUMNS.stream().anyMatch(p->r.contains(p.x(),p.z()));
    }
    private TownSquare() {}
}
