package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** No gamerule write. Global raid suppression remains in the separate controls package. */
public final class RegionalRaids {
    public static boolean protectedAt(ServerLevel level,BlockPos position) {
        var config=ZonedVillages.CONFIG;
        return level.dimension().equals(Level.OVERWORLD) && position!=null
                && RegionalRaidPolicy.inside(position.getX(),position.getZ(),config.centerX(),config.centerZ(),config.radii()[0]);
    }
    private RegionalRaids() {}
}
