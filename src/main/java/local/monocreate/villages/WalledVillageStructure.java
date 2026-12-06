package local.monocreate.villages;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

public final class WalledVillageStructure extends Structure {
    public static final MapCodec<WalledVillageStructure> CODEC = simpleCodec(WalledVillageStructure::new);

    public WalledVillageStructure(StructureSettings settings) { super(settings); }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        int x = context.chunkPos().getMiddleBlockX() - 40;
        int z = context.chunkPos().getMiddleBlockZ() - 40;
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
        // Noise height queries only: do not request neighbouring chunks from a generation worker.
        for (int dx = 0; dx <= 80; dx += 8) {
            for (int dz = 0; dz <= 80; dz += 8) {
                int sampleX = x + dx, sampleZ = z + dz;
                int height = height(context, sampleX, sampleZ);
                if (ground(context, sampleX, sampleZ) < height) return Optional.empty();
                lowest = Math.min(lowest, height);
                highest = Math.max(highest, height);
            }
        }
        int approach = height(context, x + 40, z + AuthoredPerimeter.MIN_Z);
        int southApproach = height(context, x + 40, z + AuthoredPerimeter.MAX_Z);
        if (ground(context, x + 40, z + AuthoredPerimeter.MIN_Z) < approach
                || ground(context,x+40,z+AuthoredPerimeter.MAX_Z)<southApproach) return Optional.empty();
        lowest = Math.min(lowest, approach);
        highest = Math.max(highest, approach);
        lowest = Math.min(lowest,southApproach); highest = Math.max(highest,southApproach);
        if (highest - lowest > ZonedVillages.CONFIG.walledMaxSlope()
                || highest + DenseVillageLayout.CLEARANCE >= context.heightAccessor().getMaxBuildHeight()) {
            return Optional.empty();
        }
        int floor = highest - 1;
        if(floor< context.heightAccessor().getMinBuildHeight()+5)return Optional.empty();
        int approachDrop = highest - approach;
        int southDrop = highest-southApproach;
        long layoutSeed=context.seed() ^ (long)context.chunkPos().x*341873128712L
                ^ (long)context.chunkPos().z*132897987541L;
        var biome=context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x+40),QuartPos.fromBlock(floor),
                QuartPos.fromBlock(z+40),context.randomState().sampler());
        String theme=DenseVillageLayout.theme(biome.unwrapKey().map(key->key.location().toString()).orElse("plains"));
        DenseVillageLayout.Plan plan;
        try {plan=DenseVillageLayout.create(layoutSeed,theme);}
        catch(IllegalStateException unsuitable) {return Optional.empty();}
        return Optional.of(new GenerationStub(new BlockPos(x + 40, floor, z + 40), builder ->
                builder.addPiece(new WalledVillagePiece(x, floor, z, approachDrop,southDrop,
                        context.heightAccessor().getMinBuildHeight(),plan))));
    }

    private static int height(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
    }

    private static int ground(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                context.heightAccessor(), context.randomState());
    }

    @Override
    public StructureType<?> type() { return VillageWorldgen.WALLED.get(); }
}
