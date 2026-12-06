package local.monocreate.villages.mixin;

import local.monocreate.villages.WindowClimbingSafety;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorMixin {
    @Inject(method = "getPathTypeOfMob(Lnet/minecraft/world/level/pathfinder/PathfindingContext;IIILnet/minecraft/world/entity/Mob;)Lnet/minecraft/world/level/pathfinder/PathType;",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void monocreate$avoidWindowLadderRoutes(PathfindingContext context, int x, int y, int z,
            Mob mob, CallbackInfoReturnable<PathType> cir) {
        if (!(mob instanceof Villager)) return;
        // Use the same integer occupied dimensions as NodeEvaluator, including babies.
        int width = Mth.floor(mob.getBbWidth() + 1.0F);
        int height = Mth.floor(mob.getBbHeight() + 1.0F);
        if (WindowClimbingSafety.intersects(context.level(),
                new AABB(x, y, z, x + width, y + height, z + width))) {
            cir.setReturnValue(PathType.BLOCKED);
        }
    }
}
