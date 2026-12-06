package local.monocreate.villages;

import local.monocreate.villages.mixin.AsyncSearchChunkAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Original local MIT command-only search, Materie/AI assistance, 2026-12-02.
 * One global job, one outstanding chunk request, at most one candidate per tick.
 * No synchronous feasibility/whole-locate calls and no background world access.
 */
final class WalledVillageSearch {
    private static final System.Logger LOG = System.getLogger("monocreate_villages.search");
    private static final TicketType<Long> TICKET =
            TicketType.create("monocreate_walled_search", Comparator.<Long>naturalOrder());
    private static final long TIMEOUT = 600_000_000_000L; // Ten wall-clock minutes.
    private Job job;

    WalledVillageSearch() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> {
            if (job != null && job.level.getServer() == event.getServer()) finish("server stopping", false);
        });
    }

    int start(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        var level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("Use /fortvillage in the Overworld."));
            return 0;
        }
        if (job != null) {
            source.sendFailure(Component.literal("A walled search is already running. Use /fortvillage status or cancel."));
            return 0;
        }
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var holder = registry.getHolder(ResourceLocation.parse("monocreate_villages:walled_village"));
        if (holder.isEmpty()) {
            source.sendFailure(Component.literal("No installed custom walled structure."));
            return 0;
        }
        var placements = level.getChunkSource().getGeneratorState().getPlacementsForStructure(holder.get());
        if (placements.size() != 1 || !(placements.getFirst() instanceof RandomSpreadStructurePlacement spread)) {
            source.sendFailure(Component.literal("Unsupported walled placement; no blocking fallback was attempted."));
            return 0;
        }
        job = new Job(source, level, player.getUUID(), BlockPos.containing(source.getPosition()),
                holder.get().value(), spread);
        source.sendSuccess(() -> Component.literal(
                "Searching for a generated walled village in tick-sized steps. You can keep playing. "
                + "Use /fortvillage status or cancel. Search may generate candidate structure metadata."), false);
        LOG.log(System.Logger.Level.INFO, "[Walled search] started origin=" + job.origin);
        return 1;
    }

    int status(CommandSourceStack source) {
        String message = job == null ? "No walled search running." : job.description();
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    int cancel(CommandSourceStack source) {
        if (job == null) return status(source);
        finish("cancelled by operator", true);
        return 1;
    }

    private void tick(ServerTickEvent.Post event) {
        if (job == null || job.level.getServer() != event.getServer()) return;
        Job current = job;
        long began = System.nanoTime();
        try {
            var player = current.level.getServer().getPlayerList().getPlayer(current.player);
            if (player == null || player.serverLevel() != current.level || !player.hasPermissions(2)) {
                finish("requester disconnected, changed dimension or lost permission", false);
                return;
            }
            if (began - current.started > TIMEOUT) {
                finish("time limit reached; search incomplete, not proof of absence", true);
                return;
            }
            advance(current);
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.ERROR, "[Walled search] failed", failure);
            finish("failed; see server log", true);
        } finally {
            current.maxStepNanos = Math.max(current.maxStepNanos, System.nanoTime() - began);
        }
    }

    private void advance(Job current) {
        if (current.pending != null) {
            if (!current.pending.isDone()) return; // Never join a pending chunk future.
            ChunkAccess chunk = current.pending.getNow(null).orElse(null);
            current.maxWaitNanos = Math.max(current.maxWaitNanos, System.nanoTime() - current.requested);
            if (chunk == null) {
                finish("chunk request unavailable; search incomplete", true);
                return;
            }
            if (current.arriving) {
                if (!(chunk instanceof LevelChunk full)) {
                    finish("destination is not ready; no teleport attempted", true);
                    return;
                }
                var player = current.level.getServer().getPlayerList().getPlayer(current.player);
                BlockPos pos = current.best;
                if (player == null || player.serverLevel() != current.level
                        || !current.level.getWorldBorder().isWithinBounds(pos)) {
                    finish("requester/destination changed; no teleport attempted", true);
                    return;
                }
                int y = Math.min(current.level.getMaxBuildHeight() - 2,
                        full.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) + 1);
                player.teleportTo(current.level, pos.getX() + 0.5, y, pos.getZ() + 0.5,
                        player.getYRot(), player.getXRot());
                player.fallDistance = 0;
                finish("teleported to generated monocreate_villages:walled_village at "
                        + pos.getX() + ", " + y + ", " + pos.getZ(), true);
                return;
            }
            var start = chunk.getStartForStructure(current.structure);
            if (start != null && start.isValid()) {
                BlockPos pos = current.placement.getLocatePos(current.held);
                double distance = pos.distSqr(current.origin);
                if (current.level.getWorldBorder().isWithinBounds(pos) && distance < current.bestDistance) {
                    current.best = pos;
                    current.bestDistance = distance;
                }
            }
            current.release();
            current.pending = null;
            current.checked++;
            if (current.checked % 50 == 0) {
                current.source.sendSuccess(() -> Component.literal(current.description()), false);
                LOG.log(System.Logger.Level.INFO, "[Walled search] " + current.description());
            }
            return; // Do not start another candidate on the completion tick.
        }
        WalledSearchCursor.Cell cell = current.cursor.next();
        if (cell == null || cell.ring() != current.ring) {
            if (current.best != null) {
                current.arriving = true;
                current.request(new ChunkPos(current.best), ChunkStatus.FULL);
                return;
            }
            if (cell == null) {
                finish("no generated walled village found within the placement-ring limit", true);
                return;
            }
            current.ring = cell.ring();
        }
        int spacing = current.placement.spacing();
        int regionX = Math.floorDiv(current.origin.getX() >> 4, spacing) + cell.x();
        int regionZ = Math.floorDiv(current.origin.getZ() >> 4, spacing) + cell.z();
        ChunkPos candidate = current.placement.getPotentialStructureChunk(
                current.level.getSeed(), regionX * spacing, regionZ * spacing);
        // Placement rules are cheap; actual validity is read from the async generated start.
        if (current.level.getWorldBorder().isWithinBounds(candidate.getMiddleBlockPosition(0))
                && current.placement.isStructureChunk(current.level.getChunkSource().getGeneratorState(),
                        candidate.x, candidate.z)) {
            current.request(candidate, ChunkStatus.STRUCTURE_STARTS);
        }
    }

    private void finish(String reason, boolean notify) {
        Job old = job;
        if (old == null) return;
        job = null;
        old.release();
        // Futures belong to the chunk system. Release our ticket, do not cancel shared work.
        old.pending = null;
        LOG.log(System.Logger.Level.INFO, "[Walled search] " + reason + "; " + old.description());
        if (notify) old.source.sendSuccess(() -> Component.literal("Walled search: " + reason + "."), false);
    }

    private static final class Job {
        final CommandSourceStack source;
        final ServerLevel level;
        final UUID player;
        final BlockPos origin;
        final Structure structure;
        final RandomSpreadStructurePlacement placement;
        final WalledSearchCursor cursor = new WalledSearchCursor(100);
        final long started = System.nanoTime();
        CompletableFuture<ChunkResult<ChunkAccess>> pending;
        ChunkPos held;
        int heldLevel, ring, checked;
        long requested, maxStepNanos, maxWaitNanos;
        BlockPos best;
        double bestDistance = Double.POSITIVE_INFINITY;
        boolean arriving;

        Job(CommandSourceStack source, ServerLevel level, UUID player, BlockPos origin,
                Structure structure, RandomSpreadStructurePlacement placement) {
            this.source = source; this.level = level; this.player = player;
            this.origin = origin; this.structure = structure; this.placement = placement;
        }

        void request(ChunkPos pos, ChunkStatus status) {
            if (held != null || pending != null) throw new IllegalStateException("Overlapping chunk request");
            held = pos;
            heldLevel = ChunkLevel.byStatus(status);
            level.getChunkSource().chunkMap.getDistanceManager().addTicket(TICKET, held, heldLevel, held.toLong());
            requested = System.nanoTime();
            if (!level.getServer().isSameThread()) throw new IllegalStateException("Search scheduling off server thread");
            pending = ((AsyncSearchChunkAccess) level.getChunkSource())
                    .monocreate$requestSearchChunk(pos.x, pos.z, status, true);
        }

        void release() {
            if (held != null) {
                level.getChunkSource().chunkMap.getDistanceManager().removeTicket(TICKET, held, heldLevel, held.toLong());
                held = null;
            }
        }

        String description() {
            return "Walled search ring=" + ring + "/100, checked=" + checked
                    + ", waiting=" + (pending != null) + ", arrival=" + arriving
                    + ", maxStepMs=" + maxStepNanos / 1_000_000.0
                    + ", maxAsyncWaitMs=" + maxWaitNanos / 1_000_000.0;
        }
    }
}
