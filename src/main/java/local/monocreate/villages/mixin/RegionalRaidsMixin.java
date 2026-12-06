package local.monocreate.villages.mixin;

import local.monocreate.villages.RegionalRaids;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.entity.raid.Raids;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import java.util.List;

@Mixin(Raids.class)
public abstract class RegionalRaidsMixin {
    @Shadow @Final private ServerLevel level;
    @Inject(method="createOrExtendRaid",at=@At("HEAD"),cancellable=true,require=1)
    private void villages$trigger(ServerPlayer player,BlockPos omen,CallbackInfoReturnable<Raid> result) {
        if(RegionalRaids.protectedAt(level,omen))result.setReturnValue(null);
    }
    @Inject(method="createOrExtendRaid",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/raid/Raids;getOrCreateRaid(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/entity/raid/Raid;"),
            locals=LocalCapture.CAPTURE_FAILHARD,cancellable=true,require=1)
    private void villages$poiCenter(ServerPlayer player,BlockPos omen,CallbackInfoReturnable<Raid> result,
            DimensionType type,List<PoiRecord> pois,int count,Vec3 sum,BlockPos center) {
        if(RegionalRaids.protectedAt(level,center))result.setReturnValue(null);
    }
    @Inject(method="createOrExtendRaid",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/raid/Raid;isStarted()Z",ordinal=0),
            locals=LocalCapture.CAPTURE_FAILHARD,cancellable=true,require=1)
    private void villages$reused(ServerPlayer player,BlockPos omen,CallbackInfoReturnable<Raid> result,
            DimensionType type,List<PoiRecord> pois,int count,Vec3 sum,BlockPos center,Raid raid) {
        if(RegionalRaids.protectedAt(level,raid.getCenter())) {
            raid.stop();level.getRaids().setDirty();result.setReturnValue(null);
        }
    }
    @Inject(method="canJoinRaid",at=@At("HEAD"),cancellable=true,require=1)
    private static void villages$recruit(Raider raider,Raid raid,CallbackInfoReturnable<Boolean> result) {
        if(raider!=null && raider.level() instanceof ServerLevel level
                && (RegionalRaids.protectedAt(level,raider.blockPosition())
                || raid!=null && RegionalRaids.protectedAt(level,raid.getCenter())))result.setReturnValue(false);
    }
}
