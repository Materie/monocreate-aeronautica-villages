package local.monocreate.villages;

import java.util.function.IntFunction;

/** Pure column-pattern rule. A single ladder hatch must never match. */
public final class WindowClimbingRules {
    public enum Kind { OTHER, LADDER, VERTICAL_TRAPDOOR }
    public record Cell(Kind kind, int facing) {}
    public static final Cell OTHER = new Cell(Kind.OTHER, -1);

    @FunctionalInterface
    public interface Grid {
        Cell get(int x, int y, int z);
    }

    private WindowClimbingRules() {}

    /** Is the tested cell part of ladder + two vertical, same-facing shutters? */
    public static boolean hazardousCell(IntFunction<Cell> column) {
        Cell current = column.apply(0);
        if (current.kind() == Kind.OTHER) return false;
        // A cell may be the ladder, lower shutter or upper shutter.
        for (int base = -2; base <= 0; base++) {
            Cell ladder = column.apply(base);
            if (ladder.kind() != Kind.LADDER) continue;
            Cell lower = column.apply(base + 1);
            Cell upper = column.apply(base + 2);
            if (lower.kind() == Kind.VERTICAL_TRAPDOOR
                    && upper.kind() == Kind.VERTICAL_TRAPDOOR
                    && ladder.facing() == lower.facing() && ladder.facing() == upper.facing()) return true;
        }
        return false;
    }

    /** The center ladder and one same-facing ladder on either side along the wall. */
    private static boolean restrictedLadder(Grid grid) {
        Cell current = grid.get(0, 0, 0);
        if (current.kind() != Kind.LADDER) return false;
        if (hazardousCell(y -> grid.get(0, y, 0))) return true;
        // Minecraft's horizontal IDs: S=0, W=1, N=2, E=3.
        int dx = current.facing() % 2 == 0 ? 1 : 0;
        int dz = current.facing() % 2 == 0 ? 0 : 1;
        for (int side : new int[]{-1, 1}) {
            int x = dx * side, z = dz * side;
            Cell neighbor = grid.get(x, 0, z);
            if (neighbor.kind() == Kind.LADDER && neighbor.facing() == current.facing()
                    && hazardousCell(y -> grid.get(x, y, z))) return true;
        }
        return false;
    }

    /** Includes the standing cell above side ladders so routes cannot hop onto them. */
    public static boolean avoidCell(Grid grid) {
        if (hazardousCell(y -> grid.get(0, y, 0)) || restrictedLadder(grid)) return true;
        return restrictedLadder((x, y, z) -> grid.get(x, y - 1, z));
    }
}
