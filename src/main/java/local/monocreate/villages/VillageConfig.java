package local.monocreate.villages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;

public record VillageConfig(int centerX, int centerZ, int[] radii, double outerKeepChance,
                            int horizontalBuffer, int belowBuffer, int aboveBuffer,
                            int tidalBuffer, int tidalSeabedBuffer, int walledMaxSlope,
                            int safeZoneSurfaceDepth) {
    public static VillageConfig load(Path path) {
        try {
            if (Files.notExists(path)) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, DEFAULTS);
            }
            Properties p = new Properties();
            try (var reader = Files.newBufferedReader(path)) { p.load(reader); }
            int[] radii = Arrays.stream(p.getProperty("radii", "500,1500,3000,6000,10000").split(","))
                    .map(String::trim).mapToInt(Integer::parseInt).toArray();
            if (radii.length != 5) throw new IllegalArgumentException("Exactly five radii required");
            int last = 0;
            for (int radius : radii) {
                if (radius <= last || radius > 30000000) {
                    throw new IllegalArgumentException("Radii must be positive, increasing, <= 30000000");
                }
                last = radius;
            }
            double chance = Double.parseDouble(p.getProperty("max_danger_keep_chance", "0.25").trim());
            if (!Double.isFinite(chance) || chance < 0 || chance > 1) {
                throw new IllegalArgumentException("max_danger_keep_chance must be 0..1");
            }
            return new VillageConfig(integer(p, "center_x", 0, -30000000, 30000000),
                    integer(p, "center_z", 0, -30000000, 30000000), radii, chance,
                    integer(p, "protection_horizontal_buffer", 16, 0, 32),
                    integer(p, "protection_below_buffer", 8, 0, 32),
                    integer(p, "protection_above_buffer", 16, 0, 64),
                    integer(p, "tidal_horizontal_buffer", 64, 16, 128),
                    integer(p, "tidal_seabed_buffer", 4, 0, 16),
                    integer(p, "walled_max_height_difference", 6, 0, 6),
                    integer(p, "safe_zone_surface_depth", 16, -1, 128));
        } catch (IOException | IllegalArgumentException e) {
            // Never silently generate permanent terrain with a different policy after a typo.
            throw new IllegalStateException("Invalid village policy: " + path, e);
        }
    }

    private static int integer(Properties p, String key, int fallback, int min, int max) {
        int value = Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim());
        if (value < min || value > max) throw new IllegalArgumentException(key + " out of range");
        return value;
    }

    public static final String DEFAULTS = """
            # Server/integrated-server policy. Restart to apply. Decide before pregeneration.
            # Overworld only. Distances are Euclidean BLOCK radii, not diameters.
            center_x=0
            center_z=0
            # Safe, danger 1, danger 2, danger 3, danger 4 upper bounds (exclusive).
            radii=500,1500,3000,6000,10000
            # Deny NATURAL monsters in ring 0, this far below local surface and all above.
            # -1 disables this additional rule; deep caves and special spawns are unchanged.
            safe_zone_surface_depth=16
            # Fraction of eligible outer fortified candidate chunks retained, deterministic by seed.
            max_danger_keep_chance=0.25
            # Fixed generated structure PIECE boxes; villagers/beds cannot expand protection.
            protection_horizontal_buffer=16
            protection_below_buffer=8
            protection_above_buffer=16
            # Whole-town envelope, down to the local seabed (not deep caves below it).
            tidal_horizontal_buffer=64
            tidal_seabed_buffer=4
            # Prototype platform rejects more uneven terrain; gate approach supports <=6.
            walled_max_height_difference=6
            """;
}
