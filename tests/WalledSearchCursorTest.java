package local.monocreate.villages;

import java.util.HashSet;

/** Original local MIT, Materie/AI assistance, 2026-12-02. No game/world fixture. */
public final class WalledSearchCursorTest {
    public static void main(String[] args) {
        for (int limit : new int[]{0, 1, 2, 10, 100}) {
            var cursor = new WalledSearchCursor(limit);
            var seen = new HashSet<String>();
            var counts = new int[limit + 1];
            int previous = 0;
            for (WalledSearchCursor.Cell cell; (cell = cursor.next()) != null;) {
                assert cell.ring() >= previous;
                assert cell.ring() == Math.max(Math.abs(cell.x()), Math.abs(cell.z()));
                assert seen.add(cell.x() + ":" + cell.z()) : "Duplicate corner/region";
                counts[cell.ring()]++;
                previous = cell.ring();
            }
            assert seen.size() == (2 * limit + 1) * (2 * limit + 1);
            assert counts[0] == 1;
            for (int ring = 1; ring <= limit; ring++) assert counts[ring] == 8 * ring;
            assert cursor.next() == null;
        }
        for (int invalid : new int[]{-1, 101}) {
            try { new WalledSearchCursor(invalid); throw new AssertionError("Bad bound accepted"); }
            catch (IllegalArgumentException expected) {}
        }
        System.out.println("PASS resumable walled placement cursor: bounded, ordered, unique, complete perimeters");
    }
}
