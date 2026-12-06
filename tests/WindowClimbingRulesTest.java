import local.monocreate.villages.WindowClimbingRules;
import local.monocreate.villages.WindowClimbingRules.Cell;
import local.monocreate.villages.WindowClimbingRules.Kind;
import java.util.Map;
import java.util.HashMap;

public final class WindowClimbingRulesTest {
    private static boolean matches(Map<Integer, Cell> column, int y) {
        return WindowClimbingRules.hazardousCell(offset -> column.getOrDefault(y + offset, WindowClimbingRules.OTHER));
    }

    private record Pos(int x, int y, int z) {}

    private static boolean avoids(Map<Pos, Cell> cells, int x, int y, int z) {
        return WindowClimbingRules.avoidCell((dx, dy, dz) ->
                cells.getOrDefault(new Pos(x + dx, y + dy, z + dz), WindowClimbingRules.OTHER));
    }

    private static void testSideLadders(int facing, int originX, int originZ) {
        Cell ladder = new Cell(Kind.LADDER, facing);
        Cell shutter = new Cell(Kind.VERTICAL_TRAPDOOR, facing);
        int dx = facing % 2 == 0 ? 1 : 0;
        int dz = facing % 2 == 0 ? 0 : 1;
        var cells = new HashMap<Pos, Cell>();
        // Shift through positive and negative chunk boundaries; coordinates must not matter.
        for (int side = -2; side <= 2; side++) {
            cells.put(new Pos(originX + side * dx, 0, originZ + side * dz), ladder);
        }
        cells.put(new Pos(originX, 1, originZ), shutter);
        cells.put(new Pos(originX, 2, originZ), shutter);
        for (int side = -1; side <= 1; side++) {
            int x = originX + side * dx, z = originZ + side * dz;
            assert avoids(cells, x, 0, z) : "ladder strip cell";
            assert avoids(cells, x, 1, z) : "standing/hopping cell above strip";
        }
        assert avoids(cells, originX, 2, originZ) : "upper shutter";
        assert !avoids(cells, originX, 3, originZ) : "do not extend above shutters";
        for (int side : new int[]{-2, 2}) {
            assert !avoids(cells, originX + side * dx, 0, originZ + side * dz) : "no recursive spread";
            assert !avoids(cells, originX + side * dx, 1, originZ + side * dz);
        }
        // Ladders perpendicular to the wall are not part of the decorative strip.
        cells.put(new Pos(originX + dz, 0, originZ + dx), ladder);
        assert !avoids(cells, originX + dz, 0, originZ + dx);
        // A differently facing ladder immediately beside the window remains unaffected.
        cells.put(new Pos(originX + dx, 0, originZ + dz), new Cell(Kind.LADDER, (facing + 1) % 4));
        assert !avoids(cells, originX + dx, 0, originZ + dz);
        assert !avoids(cells, originX + dx, 1, originZ + dz);
        // Removing the second shutter makes the entire three-ladder strip usable.
        cells.remove(new Pos(originX, 2, originZ));
        for (int side = -2; side <= 2; side++) {
            for (int y = 0; y <= 2; y++) {
                assert !avoids(cells, originX + side * dx, y, originZ + side * dz) : "single hatch";
            }
        }
        // Two shutters without the central ladder must not reserve surrounding ladders.
        cells.put(new Pos(originX, 2, originZ), shutter);
        cells.remove(new Pos(originX, 0, originZ));
        assert !avoids(cells, originX - dx, 0, originZ - dz);
    }

    public static void main(String[] args) {
        for (int facing = 0; facing < 4; facing++) {
            for (int origin : new int[]{-17, -16, -1, 0, 15, 16}) testSideLadders(facing, origin, origin);
            Cell ladder = new Cell(Kind.LADDER, facing);
            Cell shutter = new Cell(Kind.VERTICAL_TRAPDOOR, facing);
            var doubleShutters = Map.of(0, ladder, 1, shutter, 2, shutter);
            for (int y = 0; y <= 2; y++) assert matches(doubleShutters, y);
            assert !matches(doubleShutters, -1);
            assert !matches(doubleShutters, 3);
            // Single hatch stays usable, at both the ladder and hatch cells.
            var single = Map.of(0, ladder, 1, shutter);
            assert !matches(single, 0);
            assert !matches(single, 1);
            assert !matches(Map.of(0, ladder), 0);
            assert !matches(Map.of(1, shutter, 2, shutter), 1);
            // Horizontal shutters decode as OTHER; two separated shutters do not match.
            assert !matches(Map.of(0, ladder, 1, shutter, 3, shutter), 0);
            assert !matches(Map.of(0, ladder, 2, shutter), 0);
            for (int different = 0; different < 4; different++) {
                if (different == facing) continue;
                Cell wrong = new Cell(Kind.VERTICAL_TRAPDOOR, different);
                assert !matches(Map.of(0, ladder, 1, wrong, 2, shutter), 0);
                assert !matches(Map.of(0, ladder, 1, shutter, 2, wrong), 0);
            }
        }
        assert !matches(Map.of(), 0);
        System.out.println("Window rules passed: center/side ladders and standing cells, four rotations, +/- chunk seams, single hatches, orientation/distance exclusions.");
    }
}
