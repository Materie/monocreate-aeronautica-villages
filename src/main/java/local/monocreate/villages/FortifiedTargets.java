package local.monocreate.villages;

import java.util.List;

/** Exact registry IDs, not biome names; also usable by the standalone policy tests. */
public final class FortifiedTargets {
    public record Target(String name, String label, List<String> ids) {}

    public static final List<Target> ALL = List.of(
            new Target("walled", "Custom walled village", List.of("monocreate_villages:walled_village")),
            new Target("tidal", "Tidal Town", List.of("joshie:village_ocean")),
            ctov("plains"), ctov("taiga"), ctov("mesa"), ctov("swamp"),
            new Target("terralith", "Terralith fortified", List.of("terralith:fortified_village")),
            new Target("terralith_desert", "Terralith desert", List.of("terralith:fortified_desert_village")));

    private static Target ctov(String style) {
        return new Target("ctov_" + style, "CTOV " + style, List.of(
                "ctov:small/village_" + style + "_fortified",
                "ctov:medium/village_" + style + "_fortified",
                "ctov:large/village_" + style + "_fortified"));
    }

    private FortifiedTargets() {}
}
