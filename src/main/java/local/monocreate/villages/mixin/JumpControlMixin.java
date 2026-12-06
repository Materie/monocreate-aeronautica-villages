package local.monocreate.villages.mixin;

import local.monocreate.villages.WindowClimbingSafety;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(JumpControl.class)
public abstract class JumpControlMixin {
    @Shadow @Final private Mob mob;
    @Shadow protected boolean jump;

    @Inject(method = "tick()V", at = @At("HEAD"), require = 1)
    private void monocreate$avoidJumpingIntoWindowLadders(CallbackInfo ci) {
        if (jump && mob instanceof Villager && WindowClimbingSafety.blocksJump(mob)) jump = false;
    }
}
