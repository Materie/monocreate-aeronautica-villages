package local.monocreate.villages;

/** Shared part geometry for layout-7 plans, including persisted dependency template IDs. */
public final class WalledLayout {
    public static final int FOUNDATION = 16;
    public record Part(String id, int x, int z, int turn, int width, int height, int depth) {}
    public record Rect(int minX, int minZ, int maxX, int maxZ) {
        public boolean overlaps(Rect other) {
            return minX <= other.maxX && maxX >= other.minX && minZ <= other.maxZ && maxZ >= other.minZ;
        }
        public boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }
    }
    public static int[] rotate(int x, int z, int turn) {
        return switch (turn) {
            case 0 -> new int[]{x,z};
            case 1 -> new int[]{-z,x};
            case 2 -> new int[]{-x,-z};
            case 3 -> new int[]{z,-x};
            default -> throw new IllegalArgumentException("Invalid quarter turn");
        };
    }

    public static Rect bounds(Part part) {
        int[] opposite = rotate(part.width - 1, part.depth - 1, part.turn);
        return new Rect(part.x + Math.min(0, opposite[0]), part.z + Math.min(0, opposite[1]),
                part.x + Math.max(0, opposite[0]), part.z + Math.max(0, opposite[1]));
    }

    private WalledLayout() {}
}
