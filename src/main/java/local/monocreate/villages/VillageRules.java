package local.monocreate.villages;

/** Pure policy: deliberately independent of Minecraft for boundary/determinism tests. */
public final class VillageRules {
    public enum Kind { OTHER, NORMAL, FORTIFIED, WALLED, TIDAL }

    public static Kind kind(String id) {
        if (id == null) return Kind.OTHER;
        if (id.equals("monocreate_villages:walled_village")) return Kind.WALLED;
        if (id.equals("joshie:village_ocean")) return Kind.TIDAL;
        if (id.matches("natures_spirit:village_(cypress|wisteria|adobe|coconut)")) return Kind.NORMAL;
        if (id.equals("terralith:fortified_village")
                || id.equals("terralith:fortified_desert_village")) return Kind.FORTIFIED;
        if (id.matches("minecraft:village_(plains|desert|savanna|snowy|taiga)")) return Kind.NORMAL;
        if (id.matches("ctov:(small|medium|large)/village_.+")) {
            return id.matches("ctov:(small|medium|large)/village_(plains|taiga|mesa|swamp)_fortified")
                    ? Kind.FORTIFIED : Kind.NORMAL;
        }
        return Kind.OTHER;
    }

    public static int zone(double x, double z, double centerX, double centerZ, int[] radii) {
        double distance = Math.hypot(x - centerX, z - centerZ);
        for (int i = 0; i < radii.length; i++) {
            if (distance < radii[i]) return i;
        }
        return radii.length;
    }

    public static boolean safeSurface(int x, int y, int z, int surfaceY, VillageConfig config) {
        return config.safeZoneSurfaceDepth() >= 0
                && zone(x, z, config.centerX(), config.centerZ(), config.radii()) == 0
                && y >= surfaceY - config.safeZoneSurfaceDepth();
    }

    public static boolean allowed(Kind kind, int zone, long seed, int chunkX, int chunkZ,
                                  double outerKeepChance) {
        if (kind == Kind.OTHER) return true;
        if (zone <= 2) return kind == Kind.NORMAL || kind == Kind.FORTIFIED || kind == Kind.TIDAL;
        if (kind != Kind.WALLED && kind != Kind.TIDAL) return false;
        return zone < 5 || sample(seed, chunkX, chunkZ) < outerKeepChance;
    }

    // One roll per candidate chunk, NOT per structure type: fallback attempts cannot undo rarity.
    public static double sample(long seed, int chunkX, int chunkZ) {
        long value = seed ^ 0x56494C4C41474553L ^ ((long) chunkX * 341873128712L)
                ^ ((long) chunkZ * 132897987541L);
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        value ^= value >>> 31;
        return (value >>> 11) * 0x1.0p-53;
    }

    public static boolean inside(int x, int y, int z, int minX, int minY, int minZ,
                                 int maxX, int maxY, int maxZ, int horizontal, int below, int above) {
        return x >= minX - horizontal && x <= maxX + horizontal
                && z >= minZ - horizontal && z <= maxZ + horizontal
                && y >= minY - below && y <= maxY + above;
    }
}
