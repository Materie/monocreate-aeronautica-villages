package local.monocreate.villages;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

final class FortifiedVillageCommand {
    static void register(RegisterCommandsEvent event, WalledVillageSearch search) {
        var root = Commands.literal("fortvillage")
                .requires(source -> source.hasPermission(2))
                .executes(context -> menu(context.getSource()));
        root.then(Commands.literal("status").executes(context -> search.status(context.getSource())));
        root.then(Commands.literal("cancel").executes(context -> search.cancel(context.getSource())));
        for (var target : FortifiedTargets.ALL) {
            var style = Commands.literal(target.name())
                    .executes(context -> target.name().equals("walled")
                            ? search.start(context.getSource())
                            : teleport(context.getSource(), target.label(), target.ids()));
            if (target.name().startsWith("ctov_")) {
                for (String size : List.of("small", "medium", "large")) {
                    var ids = target.ids().stream().filter(id -> id.startsWith("ctov:" + size + "/")).toList();
                    style.then(Commands.literal(size).executes(context ->
                            teleport(context.getSource(), target.label() + " " + size, ids)));
                }
            }
            root.then(style);
        }
        event.getDispatcher().register(root);
    }

    private static int menu(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal(
                "Fortified village inspection — click a style to teleport to its nearest example. "
                + "Search is relative to your current position; it can load/generate terrain. "
                + "Walled search is tick-batched; status/cancel are available. Other styles use synchronous locate. "
                + "Creative/spectator recommended for inspection."), false);
        for (var target : FortifiedTargets.ALL) {
            var line = button(target.label(), "/fortvillage " + target.name());
            if (target.name().startsWith("ctov_")) {
                for (String size : List.of("small", "medium", "large")) {
                    line.append(" ").append(button(size, "/fortvillage " + target.name() + " " + size));
                }
            }
            source.sendSuccess(() -> line, false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static net.minecraft.network.chat.MutableComponent button(String label, String command) {
        return Component.literal("[" + label + "]").withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    private static int teleport(CommandSourceStack source, String label, List<String> ids)
            throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var level = player.serverLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) {
            source.sendFailure(Component.literal("Use /fortvillage in the Overworld."));
            return 0;
        }
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Holder<Structure>> holders = new ArrayList<>();
        for (String id : ids) {
            registry.getHolder(ResourceKey.create(Registries.STRUCTURE, ResourceLocation.parse(id)))
                    .ifPresent(holders::add);
        }
        if (holders.isEmpty()) {
            source.sendFailure(Component.literal("No installed structures match " + label + "."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Searching for " + label
                + " (vanilla locate search limit; please wait)..."), false);
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holders), player.blockPosition(), 100, false);
        if (found == null) {
            source.sendFailure(Component.literal("No " + label
                    + " found within the locate search limit. Try another position/biome; zoning still applies."));
            return 0;
        }
        var pos = found.getFirst();
        if (!level.getWorldBorder().isWithinBounds(pos)) {
            source.sendFailure(Component.literal("Located village is outside the world border; not teleporting."));
            return 0;
        }
        // Generate/load only the located destination before measuring its actual surface.
        // Spawn above terrain/buildings, not at locate's placeholder Y or inside the town centre.
        level.getChunkAt(pos);
        int y = Math.min(level.getMaxBuildHeight() - 2,
                level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) + 1);
        String actualId = found.getSecond().unwrapKey().map(key -> key.location().toString()).orElse("unknown");
        player.teleportTo(level, pos.getX() + 0.5, y, pos.getZ() + 0.5, player.getYRot(), player.getXRot());
        player.fallDistance = 0;
        source.sendSuccess(() -> Component.literal("Teleported to " + actualId + " at "
                + pos.getX() + ", " + y + ", " + pos.getZ() + "."), false);
        return Command.SINGLE_SUCCESS;
    }

    private FortifiedVillageCommand() {}
}
