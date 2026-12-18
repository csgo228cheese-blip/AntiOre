package dev.serverdev.vision.antiore.config;

import java.util.List;
import java.util.Map;

public record PluginConfig(
        int configVersion,
        boolean enabled,
        int surfaceLayers,
        List<String> ores,
        String fillMaterial,
        Map<String, Boolean> worlds,
        boolean debug
) {
    public boolean worldEnabled(String worldName) {
        return worlds.getOrDefault(worldName, true);
    }
}