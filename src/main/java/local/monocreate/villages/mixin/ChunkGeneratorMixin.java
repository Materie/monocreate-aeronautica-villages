package local.monocreate.villages.mixin;

import local.monocreate.villages.VillageRules;
import local.monocreate.villages.ZonedVillages;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true, require = 1)
    private void monocreate$filterVillage(StructureSet.StructureSelectionEntry entry,
            StructureManager manager, RegistryAccess registries, RandomState randomState,
            StructureTemplateManager templates, long seed, ChunkAccess chunk, ChunkPos pos,
            SectionPos section, CallbackInfoReturnable<Boolean> cir) {
        var accessor = ((StructureManagerAccess) manager).monocreate$getLevel();
        if (!(accessor instanceof ServerLevelAccessor server)
                || !server.getLevel().dimension().equals(Level.OVERWORLD)) return;
        var id = registries.registryOrThrow(Registries.STRUCTURE).getKey(entry.structure().value());
        var kind = VillageRules.kind(id == null ? null : id.toString());
        if (kind == VillageRules.Kind.OTHER) return;
        var config = ZonedVillages.CONFIG;
        int zone = VillageRules.zone(pos.getMiddleBlockX(), pos.getMiddleBlockZ(),
                config.centerX(), config.centerZ(), config.radii());
        if (!VillageRules.allowed(kind, zone, seed, pos.x, pos.z, config.outerKeepChance())) {
            // False allows vanilla's structure-set loop to try other eligible entries.
            cir.setReturnValue(false);
        }
    }
}
