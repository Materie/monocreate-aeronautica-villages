package local.monocreate.villages;

/** Original local MIT, Materie/AI assistance, 2026-12-02.
 * Resumable square-region perimeter. Each region is visited once, including corners.
 */
public final class WalledSearchCursor {
    public record Cell(int x, int z, int ring) {}
    private final int maximum;
    private int ring, edgeIndex;

    public WalledSearchCursor(int maximum) {
        if (maximum < 0 || maximum > 100) throw new IllegalArgumentException("Search bound");
        this.maximum = maximum;
    }

    public Cell next() {
        if (ring > maximum) return null;
        if (ring == 0) {
            ring = 1;
            return new Cell(0, 0, 0);
        }
        int side = 2 * ring;
        int edge = edgeIndex / side, offset = edgeIndex % side;
        Cell result = switch (edge) {
            case 0 -> new Cell(-ring + offset, -ring, ring);
            case 1 -> new Cell(ring, -ring + offset, ring);
            case 2 -> new Cell(ring - offset, ring, ring);
            default -> new Cell(-ring, ring - offset, ring);
        };
        if (++edgeIndex == 8 * ring) {
            ring++;
            edgeIndex = 0;
        }
        return result;
    }
}
