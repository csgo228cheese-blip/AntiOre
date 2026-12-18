package dev.serverdev.vision.antiore;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import dev.serverdev.vision.anticore.api.AntiCoreApi;
import dev.serverdev.vision.antiore.command.AntiOreCommand;
import dev.serverdev.vision.antiore.config.ConfigLoader;
import dev.serverdev.vision.antiore.config.Messages;
import dev.serverdev.vision.antiore.config.PluginConfig;
import dev.serverdev.vision.antiore.mask.OreMaskLayer;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class AntiOrePlugin extends JavaPlugin {
    private PluginConfig config;
    private Messages messages;
    private AntiCoreApi core;
    private OreMaskLayer layer;
    private volatile boolean debug;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "messages.yml").exists()) {
            saveResource("messages.yml", false);
        }
        if (PacketEvents.getAPI() == null) {
            getLogger().severe("PacketEvents is not initialized; disabling AntiOre");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        core = getServer().getServicesManager().load(AntiCoreApi.class);
        if (core == null) {
            getLogger().severe("AntiCore is not available; disabling AntiOre");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        startRuntime();
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register("antiore", List.of("aore"), new AntiOreCommand(this)));
    }

    @Override
    public void onDisable() {
        if (core != null) {
            core.unregisterLayers(this);
        }
        layer = null;
    }

    private void startRuntime() {
        config = ConfigLoader.load(this, getLogger());
        messages = Messages.load(this);
        debug = config.debug();
        ClientVersion version = PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        layer = new OreMaskLayer(version, config, getLogger());
        core.registerLayer(this, layer);
        getLogger().info("AntiOre enabled (ores=" + config.ores().size()
                + ", surface-layers=" + config.surfaceLayers() + ")");
    }

    public void reloadPlugin() {
        core.unregisterLayers(this);
        config = ConfigLoader.load(this, getLogger());
        messages = Messages.load(this);
        debug = config.debug();
        ClientVersion version = PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        layer = new OreMaskLayer(version, config, getLogger());
        core.registerLayer(this, layer);
        for (Player player : getServer().getOnlinePlayers()) {
            core.markDirty(player);
        }
        Set<Long> chunks = new HashSet<>();
        int radius = Math.max(2, Math.min(8, getServer().getViewDistance()));
        for (Player player : getServer().getOnlinePlayers()) {
            int cx = player.getLocation().getBlockX() >> 4;
            int cz = player.getLocation().getBlockZ() >> 4;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    chunks.add((((long) (cx + dx)) << 32) ^ ((cz + dz) & 0xFFFFFFFFL));
                }
            }
        }
        for (long key : chunks) {
            int cx = (int) (key >> 32);
            int cz = (int) key;
            for (World world : getServer().getWorlds()) {
                if (!world.getPlayers().isEmpty()) {
                    world.refreshChunk(cx, cz);
                }
            }
        }
    }

    public PluginConfig config() {
        return config;
    }

    public Messages messages() {
        return messages;
    }

    public AntiCoreApi core() {
        return core;
    }

    public OreMaskLayer layer() {
        return layer;
    }

    public boolean debug() {
        return debug;
    }

    public boolean toggleDebug() {
        debug = !debug;
        if (layer != null) {
            }
        return debug;
    }
}
