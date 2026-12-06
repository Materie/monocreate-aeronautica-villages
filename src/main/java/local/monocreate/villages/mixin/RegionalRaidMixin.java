package local.monocreate.villages.mixin;

import local.monocreate.villages.RegionalRaids;
import local.monocreate.villages.RegionalRaidPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Optional;

@Mixin(Raid.class)
public abstract class RegionalRaidMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow private BlockPos center;
    @Shadow private Optional<BlockPos> waveSpawnPos;
    @Shadow public abstract void stop();
    @Shadow public abstract boolean isStopped();
    @Shadow private void setDirty() {throw new AssertionError();}
    @Shadow private BlockPos findRandomSpawnPos(int stage,int attempts) {throw new AssertionError();}
    @Unique private boolean villages$searching;

    @Unique private void villages$stop() {
        waveSpawnPos=Optional.empty();stop();setDirty();
    }
    @Inject(method="tick",at=@At("HEAD"),cancellable=true,require=1)
    private void villages$center(CallbackInfo callback) {
        if(RegionalRaids.protectedAt(level,center)) {villages$stop();callback.cancel();return;}
        if(waveSpawnPos.isPresent() && RegionalRaids.protectedAt(level,waveSpawnPos.get()))waveSpawnPos=Optional.empty();
    }
    @Inject(method="setCenter",at=@At("HEAD"),cancellable=true,require=1)
    private void villages$moving(BlockPos next,CallbackInfo callback) {
        if(RegionalRaids.protectedAt(level,next)) {villages$stop();callback.cancel();}
    }
    @Inject(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/raid/Raid;moveRaidCenterToNearbyVillageSection()V",shift=At.Shift.AFTER),cancellable=true,require=1)
    private void villages$afterMove(CallbackInfo callback) {if(isStopped())callback.cancel();}

    @Inject(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/raid/Raid;spawnGroup(Lnet/minecraft/core/BlockPos;)V",shift=At.Shift.AFTER),cancellable=true,require=1)
    private void villages$afterWave(CallbackInfo callback) {
        // A stopped/cancelled wave must not fall through into sounds or same-tick victory logic.
        if(isStopped())callback.cancel();
    }

    @Inject(method="findRandomSpawnPos",at=@At("RETURN"),cancellable=true,require=1)
    private void villages$search(int stage,int attempts,CallbackInfoReturnable<BlockPos> result) {
        if(villages$searching || !RegionalRaids.protectedAt(level,result.getReturnValue()))return;
        villages$searching=true;
        try {
            // At most FOUR extra vanilla searches, each capped to the pinned <=20 probes.
            result.setReturnValue(RegionalRaidPolicy.outsideCandidate(
                    ()->findRandomSpawnPos(stage,Math.max(1,Math.min(20,attempts))),
                    pos->RegionalRaids.protectedAt(level,pos),4));
        } finally {villages$searching=false;}
    }
    @Inject(method="spawnGroup",at=@At("HEAD"),cancellable=true,require=1)
    private void villages$wave(BlockPos position,CallbackInfo callback) {
        // Cached/mod-supplied protected candidates must stop before leader/member/health writes.
        // Ordinary searches already try outside candidates. Stopping also breaks tick's while loop.
        if(RegionalRaids.protectedAt(level,center) || RegionalRaids.protectedAt(level,position)) {
            villages$stop();callback.cancel();
        }
    }
    @Inject(method="shouldSpawnGroup",at=@At("HEAD"),cancellable=true,require=1)
    private void villages$noRetryLoop(CallbackInfoReturnable<Boolean> result) {
        if(isStopped())result.setReturnValue(false);
    }
    @Inject(method="joinRaid",at=@At("HEAD"),cancellable=true,require=1)
    private void villages$member(int wave,Raider raider,BlockPos position,boolean existing,CallbackInfo callback) {
        if(RegionalRaids.protectedAt(level,center) || RegionalRaids.protectedAt(level,
                existing || position==null?raider.blockPosition():position))callback.cancel();
    }
}
