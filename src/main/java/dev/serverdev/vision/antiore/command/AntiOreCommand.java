package dev.serverdev.vision.antiore.command;

import dev.serverdev.vision.antiore.AntiOrePlugin;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public final class AntiOreCommand implements BasicCommand {
    private final AntiOrePlugin plugin;

    public AntiOreCommand(AntiOrePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        if (!sender.hasPermission("antiore.admin")) {
            plugin.messages().send(sender, "command.no-permission", Map.of());
            return;
        }
        if (args.length == 0) {
            plugin.messages().send(sender, "command.unknown", Map.of());
            return;
        }
        switch (args[0].toLowerCase()) {
            case "reload" -> {
                long start = System.nanoTime();
                plugin.reloadPlugin();
                long millis = (System.nanoTime() - start) / 1_000_000L;
                plugin.messages().send(sender, "command.reloaded", Map.of("time", Long.toString(millis)));
            }
            case "status" -> {
                plugin.messages().send(sender, "command.status.header", Map.of());
                line(sender, "enabled", Boolean.toString(plugin.config().enabled()));
                line(sender, "ores configured", Integer.toString(plugin.config().ores().size()));
                line(sender, "surface layers", Integer.toString(plugin.config().surfaceLayers()));
                line(sender, "replacement mode", plugin.config().replacements().mode().name()
                        + (plugin.config().replacements().layer() ? " (layer)" : ""));
                line(sender, "random block lists", Integer.toString(plugin.config().replacements().randomBlocks().size()));
                line(sender, "cached chunks", Long.toString(plugin.layer().cachedChunks()));
                line(sender, "chunks with ores", Long.toString(plugin.layer().chunksWithOres()));
                line(sender, "ores hidden", Long.toString(plugin.layer().oresHidden()));
                line(sender, "debug", Boolean.toString(plugin.debug()));
            }
            case "debug" -> {
                boolean now = plugin.toggleDebug();
                plugin.messages().send(sender, now ? "command.debug-on" : "command.debug-off", Map.of());
            }
            default -> plugin.messages().send(sender, "command.unknown", Map.of());
        }
    }

    private void line(CommandSender sender, String key, String value) {
        plugin.messages().send(sender, "command.status.line", Map.of("key", key, "value", value));
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase();
            return List.of("status", "reload", "debug").stream().filter(s -> s.startsWith(prefix)).toList();
        }
        return List.of();
    }

    @Override
    public String permission() {
        return "antiore.admin";
    }
}