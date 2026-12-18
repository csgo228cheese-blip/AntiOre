package dev.serverdev.vision.antiore.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

public final class ConfigLoader {
    private ConfigLoader() {
    }

    public static PluginConfig load(JavaPlugin plugin, Logger logger) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "config.yml"));
        int version = yaml.getInt("config-version", 1);
        if (version != 1) {
            logger.warning("Unknown config-version " + version + "; loading with v1 semantics");
        }
        List<String> ores = yaml.getStringList("ores");
        if (ores.isEmpty()) {
            logger.warning("ores list is empty; AntiOre will not hide anything");
        }
        Map<String, Boolean> worlds = new HashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection("worlds");
        if (section != null) {
            for (String name : section.getKeys(false)) {
                worlds.put(name, section.getBoolean(name, true));
            }
        }
        return new PluginConfig(
                version,
                yaml.getBoolean("enabled", true),
                clamp(yaml.getInt("surface-layers", 5)),
                List.copyOf(ores),
                yaml.getString("fill-material", "AUTO"),
                Map.copyOf(worlds),
                yaml.getBoolean("debug", false)
        );
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(32, value));
    }
}