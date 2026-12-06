package local.monocreate.villages;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/** Explicit, destructive operator preview. Does NOT relax natural generation suitability. */
final class FortPreviewCommand {
    static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("fortpreview")
                .requires(source -> source.hasPermission(2))
                .executes(context -> help(context.getSource()));
        for (String theme : List.of("plains", "desert", "savanna", "snowy", "taiga")) {
            root.then(Commands.literal(theme)
                    .executes(context -> help(context.getSource()))
                    .then(Commands.literal("confirm").executes(context ->
                            place(context.getSource(), theme, null)))
                    .then(Commands.argument("seed", LongArgumentType.longArg())
                            .then(Commands.literal("confirm").executes(context ->
                                    place(context.getSource(), theme, LongArgumentType.getLong(context, "seed"))))));
        }
        event.getDispatcher().register(root);
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal(
                "DESTRUCTIVE creative/spectator test command: /fortpreview <plains|desert|savanna|snowy|taiga> "
                + "[seed] confirm. Centres an 81x81 fort on you, with the yard one block below your feet. "
                + "Overwrites terrain/buildings, adds NPCs, and reaches up to 50 blocks north/south of you; "
                + "foundations reach 16 down and clearance 32 up. Use an empty disposable test area. "
                + "Bypasses terrain/ring/biome checks for this preview only; creates no protection claim."), false);
        return 0;
    }

    private static int place(CommandSourceStack source, String theme, Long requestedSeed)
            throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var level = player.serverLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) {
            source.sendFailure(Component.literal("Fort previews are Overworld-only."));
            return 0;
        }
        if (!player.isCreative() && !player.isSpectator()) {
            source.sendFailure(Component.literal("Use creative or spectator mode for this destructive preview."));
            return 0;
        }
        BlockPos centre = player.blockPosition();
        int desiredFloor=centre.getY()-1;
        int floor = Math.max(desiredFloor,level.getMinBuildHeight()+5);
        if (floor < level.getMinBuildHeight() + 1 || floor + 36 >= level.getMaxBuildHeight()) {
            source.sendFailure(Component.literal("Not enough vertical room. Move to a normal ground-level elevation."));
            return 0;
        }
        int x = centre.getX() - 40, z = centre.getZ() - 40;
        if (!level.getWorldBorder().isWithinBounds(new BlockPos(x, floor, z + AuthoredPerimeter.MIN_Z))
                || !level.getWorldBorder().isWithinBounds(new BlockPos(x + 80, floor, z + AuthoredPerimeter.MAX_Z))) {
            source.sendFailure(Component.literal("The full preview footprint must fit inside the world border."));
            return 0;
        }
        long seed = requestedSeed == null ? level.getSeed() ^ centre.asLong() : requestedSeed;
        try {
            var plan = DenseVillageLayout.create(seed, theme);
            // Check ALL assets before touching blocks. Wrong-size world/datapack overrides get
            // a specific error, rather than failing halfway through an otherwise valid preview.
            var parts = new ArrayList<WalledLayout.Part>(AuthoredPerimeter.WALLS);
            TownSquare.PIECES.forEach(piece->parts.add(piece.part()));
            CornerAccess.PIECES.forEach(piece->parts.add(piece.part()));
            plan.buildings().forEach(building -> parts.add(building.part()));
            for (var part : parts) {
                var id = ResourceLocation.parse(part.id());
                var template = level.getStructureManager().get(id);
                if (template.isEmpty()) {
                    source.sendFailure(Component.literal("Missing template: " + id + ". No preview blocks placed."));
                    return 0;
                }
                var size = template.get().getSize();
                if(part.id().startsWith(TownSquare.PREFIX+"lamp_") && template.get().filterBlocks(
                        BlockPos.ZERO,new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(),
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse("amendments:wall_lantern"))).size()!=2) {
                    source.sendFailure(Component.literal("The square lamp override must contain two lanterns: "+id+". No preview blocks placed."));
                    return 0;
                }
                if(part.id().equals(AuthoredPerimeter.PREFIX+"gatehouse") && template.get().filterBlocks(
                        BlockPos.ZERO,new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(),
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:white_sail"))).size()!=8) {
                    source.sendFailure(Component.literal("The authored gate override is not the portable version (expected eight restored sails). "
                            + "Do not install the raw source snapshot as a placement template. No preview blocks placed."));
                    return 0;
                }
                if (size.getX() != part.width() || size.getY() != part.height() || size.getZ() != part.depth()) {
                    source.sendFailure(Component.literal("Wrong template size: " + id + "; expected "
                            + part.width() + "x" + part.height() + "x" + part.depth()
                            + ", got " + size + ". No preview blocks placed."));
                    return 0;
                }
            }
            var piece = new WalledVillagePiece(x, floor, z, 0, 0, level.getMinBuildHeight(), plan);
            var bounds = piece.getBoundingBox();
            source.sendSuccess(() -> Component.literal("Placing " + theme + " preview, seed " + seed
                    + ", at yard Y=" + floor + " (" + plan.buildings().size() + " buildings). "
                    + (floor>desiredFloor?"Raised above the world bottom so the authored well fits safely. ":"")
                    + "Please wait."), false);
            // Load/generate destination chunks on the SERVER thread before placement. Unlike
            // the natural generation hook, this is an explicit operator action, not a worker.
            for (int cx = bounds.minX() >> 4; cx <= bounds.maxX() >> 4; cx++) {
                for (int cz = bounds.minZ() >> 4; cz <= bounds.maxZ() >> 4; cz++) {
                    level.getChunk(cx, cz);
                }
            }
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, centre.getX() + 0.5, floor + 34, centre.getZ() + 0.5,
                    player.getYRot(), player.getXRot());
            player.fallDistance = 0;
            for (int cx = bounds.minX() >> 4; cx <= bounds.maxX() >> 4; cx++) {
                for (int cz = bounds.minZ() >> 4; cz <= bounds.maxZ() >> 4; cz++) {
                    var chunk = new ChunkPos(cx, cz);
                    var clip = new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(),
                            chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight() - 1,
                            chunk.getMaxBlockZ());
                    piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                            RandomSource.create(seed ^ chunk.toLong()), clip, chunk, centre);
                }
            }
            source.sendSuccess(() -> Component.literal("Preview placed: " + piece.description()
                    + ", seed " + seed + ". You are flying above it. This is NOT a naturally generated "
                    + "protected village; repeating placement adds another population. Gate windmills initialize "
                    + "after their chunks load; allow a few seconds."), false);
            return 1;
        } catch (RuntimeException error) {
            LoggerFactory.getLogger("monocreate_villages").error("Fort preview failed at {}", centre, error);
            source.sendFailure(Component.literal("Preview failed: " + error.getClass().getSimpleName()
                    + ": " + error.getMessage() + ". See latest.log. The area may be partially changed."));
            return 0;
        }
    }

    private FortPreviewCommand() {}
}
