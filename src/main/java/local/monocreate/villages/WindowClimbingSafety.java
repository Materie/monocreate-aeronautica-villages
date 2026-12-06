package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Local block reads only: no village lookup, chunk loading or world mutations. */
public final class WindowClimbingSafety {
    private WindowClimbingSafety() {}

    private static WindowClimbingRules.Cell cell(BlockState state) {
        if (state.getBlock() instanceof LadderBlock) {
            return new WindowClimbingRules.Cell(WindowClimbingRules.Kind.LADDER,
                    state.getValue(LadderBlock.FACING).get2DDataValue());
        }
        if (state.getBlock() instanceof TrapDoorBlock && state.getValue(TrapDoorBlock.OPEN)) {
            return new WindowClimbingRules.Cell(WindowClimbingRules.Kind.VERTICAL_TRAPDOOR,
                    state.getValue(TrapDoorBlock.FACING).get2DDataValue());
        }
        return WindowClimbingRules.OTHER;
    }

    /** Tests the occupied cell volume, including narrow overlaps at block boundaries. */
    public static boolean intersects(BlockGetter level, AABB bounds) {
        for (int x = Mth.floor(bounds.minX); x < Mth.ceil(bounds.maxX); x++) {
            for (int z = Mth.floor(bounds.minZ); z < Mth.ceil(bounds.maxZ); z++) {
                for (int y = Mth.floor(bounds.minY); y < Mth.ceil(bounds.maxY); y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (WindowClimbingRules.avoidCell((dx, dy, dz) -> {
                        BlockPos sample = pos.offset(dx, dy, dz);
                        if (sample.getY() < level.getMinBuildHeight()
                                || sample.getY() >= level.getMaxBuildHeight()) return WindowClimbingRules.OTHER;
                        // Check every sampled column: side ladders may cross a chunk seam.
                        // PathNavigationRegion is already a bounded, non-loading BlockGetter.
                        if (level instanceof LevelReader reader
                                && !reader.hasChunk(sample.getX() >> 4, sample.getZ() >> 4)) {
                            return WindowClimbingRules.OTHER;
                        }
                        return cell(level.getBlockState(sample));
                    })) return true;
                }
            }
        }
        return false;
    }

    /** Also check the controller's immediate destination to stop jumping into the strip. */
    public static boolean blocksJump(Mob mob) {
        if (intersects(mob.level(), mob.getBoundingBox())) return true;
        var move = mob.getMoveControl();
        // MoveControl switches MOVE_TO to JUMPING before JumpControl.tick runs,
        // so hasWanted() alone would miss the very jump we need to suppress.
        return (move.hasWanted() || !mob.getNavigation().isDone())
                && intersects(mob.level(), mob.getBoundingBox().move(
                move.getWantedX() - mob.getX(), move.getWantedY() - mob.getY(),
                move.getWantedZ() - mob.getZ()));
    }
}
