package local.monocreate.villages.mixin;

import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import java.util.concurrent.CompletableFuture;

/** Original local MIT API bridge, Materie/AI assistance, 2026-12-02.
 * Server-thread ONLY. The public getChunkFuture wrapper managed-blocks on that
 * thread; the pinned private scheduler returns without waiting for completion.
 * No upstream method body is copied or overwritten.
 */
@Mixin(ServerChunkCache.class)
public interface AsyncSearchChunkAccess {
    @Invoker("getChunkFutureMainThread")
    CompletableFuture<ChunkResult<ChunkAccess>> monocreate$requestSearchChunk(
            int x, int z, ChunkStatus status, boolean create);
}
