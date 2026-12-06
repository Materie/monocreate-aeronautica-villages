package local.monocreate.villages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

@Mod("monocreate_villages")
public final class ZonedVillages {
    public static final VillageConfig CONFIG = VillageConfig.load(
            FMLPaths.CONFIGDIR.get().resolve("monocreate-villages.properties"));
    // Accessed only on the server thread. Weak keys don't keep closed worlds alive.
    private final Map<ServerLevel, Map<Long, CachedBoxes>> cache = new WeakHashMap<>();
    private final WalledVillageSearch walledSearch;

    public ZonedVillages(IEventBus modBus) {
        walledSearch = new WalledVillageSearch();
        VillageWorldgen.register(modBus);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event)->event.enqueueWork(CatalogValidation::validate));
        new GateMechanics();
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::checkSpawn);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, this::finalizeSpawn);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::phantoms);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.AddReloadListenerEvent event)->
                event.addListener(new RuntimeBuildingDiscovery()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent event)->{
            BuildingCatalog.clear();TemplateDetails.replace(Map.of());TemplateAttachments.clear();
        });
        System.getLogger("monocreate_villages").log(System.Logger.Level.INFO,
                "Village zoning enabled: radii 500/1500/3000/6000/10000 by default; config=" + CONFIG);
    }

    private void registerCommands(RegisterCommandsEvent event) {
        FortifiedVillageCommand.register(event, walledSearch);
        FortPreviewCommand.register(event);
        event.getDispatcher().register(Commands.literal("villagepolicy")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    var source = context.getSource();
                    var level = source.getLevel();
                    BlockPos pos = BlockPos.containing(source.getPosition());
                    int zone = VillageRules.zone(pos.getX(), pos.getZ(), CONFIG.centerX(),
                            CONFIG.centerZ(), CONFIG.radii());
                    boolean overworld = level.dimension().equals(Level.OVERWORLD);
                    boolean safeSurface = overworld && safeSurfaceAt(level, pos);
                    boolean villageProtected = overworld && protectedAt(level, pos, collectBoxes(level, new ChunkPos(pos)));
                    boolean protectedHere = safeSurface || villageProtected;
                    String type = zone <= 2 ? "existing villages (including tidal)" : "custom walled or tidal";
                    String villageInfo="";
                    var custom=level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                            .getOptional(ResourceLocation.parse("monocreate_villages:walled_village"));
                    if(custom.isPresent()) {
                        var start=level.structureManager().getStructureAt(pos,custom.get());
                        if(start.isValid()) {
                            villageInfo=start.getPieces().stream().filter(p->p instanceof WalledVillagePiece)
                                    .map(p->((WalledVillagePiece)p).description()).findFirst().orElse("");
                        }
                    }
                    final String details=villageInfo;
                    source.sendSuccess(() -> Component.literal("Village policy: dimension="
                            + level.dimension().location() + ", active=" + overworld
                            + ", zone=" + zone + ", allowed=" + type
                            + ", max-danger keep=" + CONFIG.outerKeepChance()
                             + ", naturally-spawn-protected here=" + protectedHere
                             + ", safe-zone surface=" + safeSurface
                             + ", village footprint=" + villageProtected
                            + (details.isEmpty()?"":". Settlement: "+details)
                            + ". Generation uses candidate chunk centre; this is the current block."), false);
                    return protectedHere ? 1 : 0;
                }));
    }

    public static VillageRules.Kind kind(ServerLevel level, Structure structure) {
        var id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure);
        return VillageRules.kind(id == null ? null : id.toString());
    }

    private void checkSpawn(MobSpawnEvent.PositionCheck event) {
        // Independent of village/ring/category: never spawn a mob in this local trap.
        if (WindowClimbingSafety.intersects(event.getLevel(), event.getEntity().getBoundingBox())) {
            deny(event);
            return;
        }
        if (event.getSpawnType() != MobSpawnType.NATURAL) return;
        if (event.getEntity().getType().getCategory() != MobCategory.MONSTER) return;
        ServerLevel level = event.getLevel().getLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) return;
        // Never request structure data on a generation worker (could deadlock its own chunk).
        // Vanilla natural spawning is on the server thread. Special/off-thread spawns are untouched.
        if (!level.getServer().isSameThread()) return;
        BlockPos pos = event.getEntity().blockPosition();
        if (safeSurfaceAt(level, pos)) {
            deny(event);
            return;
        }
        ChunkPos chunk = new ChunkPos(pos);
        Map<Long, CachedBoxes> worldCache = cache.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
        CachedBoxes entry = worldCache.get(chunk.toLong());
        long now = level.getGameTime();
        if (entry == null || now - entry.tick() >= 100 || now < entry.tick()) {
            entry = new CachedBoxes(now, collectBoxes(level, chunk));
            if (worldCache.size() >= 4096) worldCache.clear();
            worldCache.put(chunk.toLong(), entry);
        }
        if (protectedAt(level, pos, entry.boxes())) deny(event);
    }

    private void finalizeSpawn(FinalizeSpawnEvent event) {
        // Structure/template mobs may skip PositionCheck. Cancelling finalization alone
        // would not prevent insertion; NeoForge's spawn-cancelled flag does.
        if (WindowClimbingSafety.intersects(event.getLevel(), event.getEntity().getBoundingBox())) {
            event.setSpawnCancelled(true);
        }
        // Also cover NATURAL callers that reach finalization without PositionCheck.
        // Patrols have no ordinary PositionCheck; deliberate spawners/eggs remain exempt.
        // Regional raids are guarded separately BEFORE bookkeeping, not by EVENT cancellation.
        if ((event.getSpawnType() == MobSpawnType.NATURAL || event.getSpawnType() == MobSpawnType.PATROL)
                && event.getEntity().getType().getCategory() == MobCategory.MONSTER
                && safeSurfaceAt(event.getLevel().getLevel(), event.getEntity().blockPosition())) {
            event.setSpawnCancelled(true);
        }
    }

    private void phantoms(net.neoforged.neoforge.event.entity.player.PlayerSpawnPhantomsEvent event) {
        if(event.getEntity().level() instanceof ServerLevel level && safeSurfaceAt(level,event.getEntity().blockPosition()))
            event.setResult(net.neoforged.neoforge.event.entity.player.PlayerSpawnPhantomsEvent.Result.DENY);
    }

    private static boolean safeSurfaceAt(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(Level.OVERWORLD) || !level.getServer().isSameThread()
                || CONFIG.safeZoneSurfaceDepth() < 0
                || VillageRules.zone(pos.getX(), pos.getZ(), CONFIG.centerX(), CONFIG.centerZ(), CONFIG.radii()) != 0
                || !level.hasChunkAt(pos)) return false;
        // First free block over the highest motion-blocking block/fluid, ignoring leaves.
        // Read an already-loaded column only: no chunk generation or structure lookup.
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        return VillageRules.safeSurface(pos.getX(), pos.getY(), pos.getZ(), surfaceY, CONFIG);
    }

    private static void deny(MobSpawnEvent.PositionCheck event) {
        event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }

    private static boolean protectedAt(ServerLevel level, BlockPos p, List<ProtectionBox> boxes) {
        for (ProtectionBox box : boxes) {
            if (!box.bounds().isInside(p)) continue;
            // OCEAN_FLOOR ignores water, following the local seabed rather than protecting
            // an unlimited column or every cave under the town.
            if (!box.tidal() || p.getY() >= level.getHeight(Heightmap.Types.OCEAN_FLOOR,
                    p.getX(), p.getZ()) - CONFIG.tidalSeabedBuffer()) return true;
        }
        return false;
    }

    private static List<ProtectionBox> collectBoxes(ServerLevel level, ChunkPos chunk) {
        List<ProtectionBox> boxes = new ArrayList<>();
        Set<StructureStart> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        int reach = (Math.max(CONFIG.horizontalBuffer(), CONFIG.tidalBuffer()) + 15) / 16;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                // Do not generate surrounding chunks to decide whether a mob may spawn.
                int x = chunk.x + dx, z = chunk.z + dz;
                if (!level.hasChunk(x, z)) continue;
                for (StructureStart start : level.structureManager().startsForStructure(new ChunkPos(x, z),
                        structure -> kind(level, structure) != VillageRules.Kind.OTHER)) {
                    if (start.isValid() && seen.add(start)) {
                        if (kind(level, start.getStructure()) == VillageRules.Kind.TIDAL) {
                            BoundingBox b = start.getBoundingBox();
                            boxes.add(new ProtectionBox(new BoundingBox(b.minX() - CONFIG.tidalBuffer(),
                                    level.getMinBuildHeight(), b.minZ() - CONFIG.tidalBuffer(),
                                    b.maxX() + CONFIG.tidalBuffer(), b.maxY() + CONFIG.aboveBuffer(),
                                    b.maxZ() + CONFIG.tidalBuffer()), true));
                        } else {
                            start.getPieces().forEach(piece -> {
                                BoundingBox b = piece instanceof WalledVillagePiece walled
                                        ? walled.protectionBounds() : piece.getBoundingBox();
                                boxes.add(new ProtectionBox(new BoundingBox(b.minX() - CONFIG.horizontalBuffer(),
                                        b.minY() - CONFIG.belowBuffer(), b.minZ() - CONFIG.horizontalBuffer(),
                                        b.maxX() + CONFIG.horizontalBuffer(), b.maxY() + CONFIG.aboveBuffer(),
                                        b.maxZ() + CONFIG.horizontalBuffer()), false));
                            });
                        }
                    }
                }
            }
        }
        return List.copyOf(boxes);
    }

    private record ProtectionBox(BoundingBox bounds, boolean tidal) {}
    private record CachedBoxes(long tick, List<ProtectionBox> boxes) {}
}
