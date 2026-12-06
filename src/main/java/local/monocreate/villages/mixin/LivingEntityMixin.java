package local.monocreate.villages.mixin;

import local.monocreate.villages.WindowClimbingSafety;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "onClimbable()Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void monocreate$avoidDoubleShutterLadder(CallbackInfoReturnable<Boolean> cir) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity instanceof Villager && WindowClimbingSafety.intersects(entity.level(), entity.getBoundingBox())) {
            cir.setReturnValue(false);
        }
    }
}
