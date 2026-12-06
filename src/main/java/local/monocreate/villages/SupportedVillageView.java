package local.monocreate.villages;

import java.util.ArrayList;
import java.util.List;

/** Transient policy only. Never serialize this filtered view over the saved plan. Local MIT. */
final class SupportedVillageView {
    static boolean supported(String id) { return !id.startsWith("ctov:"); }
    record View(DenseVillageLayout.Plan placement, List<DenseVillageLayout.Cell> residents, int skipped) {}
    static View of(DenseVillageLayout.Plan saved) {
        var buildings = saved.buildings().stream().filter(b -> supported(b.part().id())).toList();
        var residents = new ArrayList<DenseVillageLayout.Cell>();
        int attributed = 0;
        for (var building : saved.buildings()) {
            // Charge the original 20-resident budget BEFORE filtering. Do not reassign skipped beds.
            int count = Math.min(Math.max(0, building.beds()), 20 - attributed);
            attributed += count;
            if (supported(building.part().id()))
                for (int i = 0; i < count; i++) residents.add(building.approach());
        }
        return new View(new DenseVillageLayout.Plan(saved.seed(), saved.theme(), buildings, saved.paths()),
                List.copyOf(residents), saved.buildings().size() - buildings.size());
    }
    private SupportedVillageView() {}
}
