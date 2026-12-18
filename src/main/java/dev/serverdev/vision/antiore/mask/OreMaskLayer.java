package dev.serverdev.vision.antiore.mask;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.LightData;
import com.github.retrooper.packetevents.protocol.world.chunk.impl.v_1_18.Chunk_v1_18;
import com.github.retrooper.packetevents.protocol.world.chunk.palette.DataPalette;
import com.github.retrooper.packetevents.protocol.world.chunk.palette.GlobalPalette;
import com.github.retrooper.packetevents.protocol.world.chunk.palette.ListPalette;
import com.github.retrooper.packetevents.protocol.world.chunk.palette.Palette;
import com.github.retrooper.packetevents.protocol.world.chunk.palette.PaletteType;
import com.github.retrooper.packetevents.protocol.world.chunk.palette.SingletonPalette;
import com.github.retrooper.packetevents.protocol.world.chunk.storage.BitStorage;
import dev.serverdev.vision.anticore.api.ChunkMaskLayer;
import dev.serverdev.vision.anticore.api.MaskedChunk;
import dev.serverdev.vision.antiore.config.PluginConfig;
import dev.serverdev.vision.core.mask.ChunkMasker;
import dev.serverdev.vision.core.visibility.PlayerVisibility;
import dev.serverdev.vision.core.world.ChunkData;
import dev.serverdev.vision.core.world.WorldData;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Logger;

/**
 * Replaces ores the player cannot see with the surrounding rock. Visible ores
 * and ores in the protected surface band stay real, matching AntiFreecam's
 * surface policy.
 */
public final class OreMaskLayer implements ChunkMaskLayer {
    private static final int ORE_TABLE_SIZE = 1 << 17;

    private final ClientVersion version;
    private final Logger logger;
    private volatile PluginConfig config;
    private boolean[] oreFlags = new boolean[ORE_TABLE_SIZE];
    private Set<Integer> extraOres = Set.of();
    private int fillOverride = -1;
    private PluginConfig.Replacements replacements =
            new PluginConfig.Replacements(PluginConfig.ReplacementMode.FILL, false, List.of());
    private List<ResolvedList> resolvedLists = List.of();
    private final Map<String, ReplacementTable> replacementTables = new ConcurrentHashMap<>();
    private final int stone;
    private final int deepslate;
    private final int netherrack;
    private final int endStone;

    private final Map<UUID, Map<Long, ChunkOres>> cache = new ConcurrentHashMap<>();
    private final LongAdder chunksWithOres = new LongAdder();
    private final LongAdder oresHidden = new LongAdder();

    public OreMaskLayer(ClientVersion version, PluginConfig config, Logger logger) {
        this.version = version;
        this.logger = logger;
        int stoneId = resolveBlock("stone", -1);
        this.stone = stoneId > 0 ? stoneId : 1;
        int deepslateId = resolveBlock("deepslate", -1);
        this.deepslate = deepslateId > 0 ? deepslateId : this.stone;
        int netherrackId = resolveBlock("netherrack", -1);
        this.netherrack = netherrackId > 0 ? netherrackId : this.stone;
        int endStoneId = resolveBlock("end_stone", -1);
        this.endStone = endStoneId > 0 ? endStoneId : this.stone;
        reload(config);
    }

    public void reload(PluginConfig newConfig) {
        this.config = newConfig;
        java.util.Set<com.github.retrooper.packetevents.protocol.world.states.type.StateType> types = new HashSet<>();
        int resolved = 0;
        for (String name : newConfig.ores()) {
            com.github.retrooper.packetevents.protocol.world.states.type.StateType type = resolveType(name);
            if (type == null) {
                logger.warning("Unknown ore material '" + name + "'; ignored");
                continue;
            }
            types.add(type);
            resolved++;
        }
        if (resolved == 0 && !newConfig.ores().isEmpty()) {
            logger.warning("No configured ore materials could be resolved; ore hiding is inactive");
        }
        boolean[] flags = new boolean[ORE_TABLE_SIZE];
        Set<Integer> extra = new HashSet<>();
        for (int id = 1; id < 65536; id++) {
            com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState state;
            try {
                state = com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState
                        .getByGlobalId(version, id, false);
            } catch (Throwable ignored) {
                continue;
            }
            if (state == null || state.getType() == null || !types.contains(state.getType())) {
                continue;
            }
            if (id < flags.length) {
                flags[id] = true;
            } else {
                extra.add(id);
            }
        }
        this.oreFlags = flags;
        this.extraOres = Set.copyOf(extra);
        String material = newConfig.fillMaterial();
        this.fillOverride = material == null || material.equalsIgnoreCase("AUTO") ? -1
                : resolveBlock(material, -1);
        this.replacements = newConfig.replacements() == null
                ? new PluginConfig.Replacements(PluginConfig.ReplacementMode.FILL, false, List.of())
                : newConfig.replacements();
        List<ResolvedList> resolvedRandom = new ArrayList<>();
        for (PluginConfig.RandomBlockList list : replacements.randomBlocks()) {
            int[] states = new int[list.blocks().size()];
            int[] weights = new int[list.blocks().size()];
            int n = 0;
            for (PluginConfig.WeightedEntry entry : list.blocks()) {
                int stateId = resolveBlock(entry.material(), -1);
                if (stateId <= 0) {
                    logger.warning("replacements.random-blocks '" + list.name()
                            + "': unknown material '" + entry.material() + "'; ignored");
                    continue;
                }
                states[n] = stateId;
                weights[n] = entry.weight();
                n++;
            }
            if (n == 0) {
                logger.warning("replacements.random-blocks '" + list.name() + "' has no resolvable blocks; ignored");
                continue;
            }
            if (n != states.length) {
                states = Arrays.copyOf(states, n);
                weights = Arrays.copyOf(weights, n);
            }
            resolvedRandom.add(new ResolvedList(list.name(), list.worlds(), list.minY(), list.maxY(), states, weights));
        }
        this.resolvedLists = List.copyOf(resolvedRandom);
        this.replacementTables.clear();
        logger.info("AntiOre resolved " + resolved + "/" + newConfig.ores().size()
                + " ores, fillOverride=" + fillOverride + " stone=" + stone + " deepslate=" + deepslate
                + ", replacements=" + replacements.mode() + (replacements.layer() ? "/layer" : "")
                + ", randomLists=" + resolvedLists.size());
        cache.clear();
    }

    /** One configured random replacement list with resolved default block-state ids. */
    private record ResolvedList(String name, Set<String> worlds, int minY, int maxY, int[] states, int[] weights) {
    }

    /** Per-world height-indexed replacement pickers (Orebfuscator randomBlocks height resolution). */
    private static final class ReplacementTable {
        final long salt;
        final int minY;
        final ReplacementPicker[] pickers;

        ReplacementTable(long salt, int minY, ReplacementPicker[] pickers) {
            this.salt = salt;
            this.minY = minY;
            this.pickers = pickers;
        }

        ReplacementPicker at(int y) {
            int index = y - minY;
            if (index < 0 || index >= pickers.length) {
                return null;
            }
            return pickers[index];
        }
    }

    private ReplacementTable buildReplacementTable(String worldName) {
        String lower = worldName.toLowerCase(Locale.ROOT);
        List<ResolvedList> matching = new ArrayList<>();
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (ResolvedList list : resolvedLists) {
            boolean worldMatches = list.worlds().isEmpty() || list.worlds().contains("*")
                    || list.worlds().contains(lower);
            if (!worldMatches) {
                continue;
            }
            matching.add(list);
            if (list.minY() < minY) minY = list.minY();
            if (list.maxY() > maxY) maxY = list.maxY();
        }
        if (matching.isEmpty() || minY > maxY) {
            return null;
        }
        // Clamp the table to Minecraft's possible world height to keep a misconfigured range harmless.
        minY = Math.max(-2048, minY);
        maxY = Math.min(2047, maxY);
        if (minY > maxY) {
            return null;
        }
        ReplacementPicker[] pickers = new ReplacementPicker[maxY - minY + 1];
        if (matching.size() == 1) {
            ResolvedList only = matching.get(0);
            ReplacementPicker picker = new ReplacementPicker(only.states(), only.weights());
            Arrays.fill(pickers, picker);
        } else {
            for (int y = minY; y <= maxY; y++) {
                LinkedHashMap<Integer, Integer> merged = new LinkedHashMap<>();
                for (ResolvedList list : matching) {
                    if (y < list.minY() || y > list.maxY()) {
                        continue;
                    }
                    int[] states = list.states();
                    int[] weights = list.weights();
                    for (int i = 0; i < states.length; i++) {
                        merged.merge(states[i], weights[i], Integer::sum);
                    }
                }
                if (merged.isEmpty()) {
                    continue;
                }
                int[] states = new int[merged.size()];
                int[] weights = new int[merged.size()];
                int i = 0;
                for (Map.Entry<Integer, Integer> entry : merged.entrySet()) {
                    states[i] = entry.getKey();
                    weights[i] = entry.getValue();
                    i++;
                }
                pickers[y - minY] = new ReplacementPicker(states, weights);
            }
        }
        long salt = (long) worldName.hashCode() * 0x9E3779B97F4A7C15L;
        return new ReplacementTable(salt, minY, pickers);
    }

    /**
     * Replacement state for one hidden ore block: the configured fill material in FILL mode, or
     * a deterministic weighted random block in RANDOM mode (falling back to fill if no list
     * matches the world/height).
     */
    private int replacementFor(World world, int chunkX, int chunkZ, int x, int y, int z) {
        PluginConfig.Replacements current = replacements;
        if (current.mode() != PluginConfig.ReplacementMode.RANDOM || resolvedLists.isEmpty()) {
            return fillFor(world, y);
        }
        ReplacementTable table = replacementTables.computeIfAbsent(world.getName(), this::buildReplacementTable);
        ReplacementPicker picker = table == null ? null : table.at(y);
        if (picker == null) {
            return fillFor(world, y);
        }
        long hash = current.layer()
                ? ReplacementPicker.hashLayer(chunkX, y, chunkZ, table.salt)
                : ReplacementPicker.hashBlock(x, y, z, table.salt);
        return picker.pick(hash);
    }

    private com.github.retrooper.packetevents.protocol.world.states.type.StateType resolveType(String name) {
        org.bukkit.Material material = org.bukkit.Material.matchMaterial(
                name.contains(":") ? name : "minecraft:" + name);
        if (material == null || !material.isBlock() || material.isAir()) {
            return null;
        }
        try {
            var state = io.github.retrooper.packetevents.util.SpigotConversionUtil
                    .fromBukkitBlockData(material.createBlockData());
            return state == null ? null : state.getType();
        } catch (Throwable error) {
            return null;
        }
    }

    /**
     * Copies a section while preserving its compact local palette. Ore-bearing
     * sections exist in every chunk at every depth; a global-palette copy would
     * cost ~7.7 KB per section and dominate the heap at view distance 32.
     */
    private BaseChunk copyCompact(BaseChunk source) {
        if (!(source instanceof Chunk_v1_18 chunk)) {
            return ChunkMasker.copySection(source, version);
        }
        DataPalette data = chunk.getChunkData();
        if (data == null || data.palette == null) {
            return ChunkMasker.copySection(source, version);
        }
        Palette palette = data.palette;
        DataPalette copyPalette;
        if (palette instanceof SingletonPalette single) {
            copyPalette = new DataPalette(new SingletonPalette(single.idToState(0)), null, PaletteType.CHUNK);
        } else if (palette instanceof GlobalPalette) {
            BitStorage storage = new BitStorage(15, 4096, data.storage.getData().clone());
            copyPalette = new DataPalette(GlobalPalette.INSTANCE, storage, PaletteType.CHUNK);
        } else {
            int bits = palette.getBits();
            int size = palette.size();
            int[] states = new int[size];
            for (int i = 0; i < size; i++) {
                states[i] = palette.idToState(i);
            }
            BitStorage storage = new BitStorage(bits, 4096, data.storage.getData().clone());
            copyPalette = new DataPalette(new ListPalette(bits, states), storage, PaletteType.CHUNK);
        }
        return new Chunk_v1_18(version, chunk.getBlockCount(), chunk.getFluidCount(),
                copyPalette, chunk.getBiomeData());
    }

    private int resolveBlock(String name, int fallback) {
        org.bukkit.Material material = org.bukkit.Material.matchMaterial(
                name.contains(":") ? name : "minecraft:" + name);
        if (material == null || !material.isBlock() || material.isAir()) {
            return fallback;
        }
        try {
            var state = io.github.retrooper.packetevents.util.SpigotConversionUtil
                    .fromBukkitBlockData(material.createBlockData());
            return state == null ? fallback : state.getGlobalId();
        } catch (Throwable error) {
            return fallback;
        }
    }

    @Override
    public int order() {
        return 100;
    }

    @Override
    public boolean enabled(World world) {
        PluginConfig current = config;
        return current.enabled() && current.worldEnabled(world.getName());
    }

    @Override
    public MaskedChunk mask(Player player, ChunkData data, Column column, LightData light,
                            PlayerVisibility visibility) {
        World world = player.getWorld();
        if (!enabled(world) || player.getGameMode() == GameMode.SPECTATOR
                || player.hasPermission("antiore.bypass")) {
            return new MaskedChunk(column, light);
        }
        ChunkOres ores = cache.computeIfAbsent(world.getUID(), id -> new ConcurrentHashMap<>())
                .computeIfAbsent(WorldData.chunkKey(data.chunkX(), data.chunkZ()), key -> new ChunkOres());
        if (!ores.indexed()) {
            ores.index(this, column, data);
        }
        if (ores.count == 0) {
            return new MaskedChunk(column, light);
        }
        Column base = ores.base(this, world, column, data);
        if (visibility == null || !visibility.hasVisibilityInChunk(data.chunkX(), data.chunkZ())) {
            return new MaskedChunk(base, light);
        }
        return new MaskedChunk(ores.reveal(this, data, base, visibility), light);
    }

    @Override
    public void onBlockChange(World world, int x, int y, int z) {
        Map<Long, ChunkOres> worldCache = cache.get(world.getUID());
        if (worldCache != null) {
            worldCache.remove(WorldData.chunkKey(x >> 4, z >> 4));
        }
    }

    @Override
    public void onChunkUnload(World world, int chunkX, int chunkZ) {
        Map<Long, ChunkOres> worldCache = cache.get(world.getUID());
        if (worldCache != null) {
            worldCache.remove(WorldData.chunkKey(chunkX, chunkZ));
        }
    }

    @Override
    public void onWorldUnload(World world) {
        cache.remove(world.getUID());
    }

    boolean isOre(int stateId) {
        if (stateId >= 0 && stateId < oreFlags.length) {
            return oreFlags[stateId];
        }
        return extraOres.contains(stateId);
    }

    private int fillFor(World world, int y) {
        if (fillOverride > 0) {
            return fillOverride;
        }
        return switch (world.getEnvironment()) {
            case NETHER -> netherrack;
            case THE_END -> endStone;
            default -> y < 0 ? deepslate : stone;
        };
    }

    public long chunksWithOres() {
        return chunksWithOres.sum();
    }

    public long oresHidden() {
        return oresHidden.sum();
    }

    public long cachedChunks() {
        long total = 0;
        for (Map<Long, ChunkOres> map : cache.values()) {
            total += map.size();
        }
        return total;
    }

    private static final class ChunkOres {
        private int[] sections = new int[64];
        private int[] positions = new int[64];
        private int[] states = new int[64];
        private int count;
        private boolean indexed;
        private int chunkX;
        private int chunkZ;
        private int minSectionY;
        private volatile Column base;

        boolean indexed() {
            return indexed;
        }

        synchronized void index(OreMaskLayer owner, Column column, ChunkData data) {
            if (indexed) {
                return;
            }
            chunkX = data.chunkX();
            chunkZ = data.chunkZ();
            minSectionY = data.minSectionY();
            data.lockSections();
            try {
                BaseChunk[] chunks = column.getChunks();
                for (int i = 0; i < chunks.length; i++) {
                    BaseChunk chunk = chunks[i];
                    if (chunk == null || chunk.isEmpty() || !mayContainOre(owner, chunk)) {
                        continue;
                    }
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                int id = chunk.getBlockId(x, y, z);
                                if (owner.isOre(id)) {
                                    append(i, (y << 8) | (z << 4) | x, id);
                                }
                            }
                        }
                    }
                }
            } finally {
                data.unlockSections();
            }
            indexed = true;
            if (count > 0) {
                owner.chunksWithOres.increment();
            }
        }

        private static boolean mayContainOre(OreMaskLayer owner, BaseChunk chunk) {
            if (!(chunk instanceof Chunk_v1_18 modern)) {
                return true;
            }
            DataPalette data = modern.getChunkData();
            if (data == null || data.palette == null) {
                return true;
            }
            Palette palette = data.palette;
            if (palette instanceof GlobalPalette) {
                return true;
            }
            int size = palette.size();
            for (int i = 0; i < size; i++) {
                if (owner.isOre(palette.idToState(i))) {
                    return true;
                }
            }
            return false;
        }

        private void append(int section, int position, int state) {
            if (count == sections.length) {
                int size = sections.length * 2;
                sections = java.util.Arrays.copyOf(sections, size);
                positions = java.util.Arrays.copyOf(positions, size);
                states = java.util.Arrays.copyOf(states, size);
            }
            sections[count] = section;
            positions[count] = position;
            states[count] = state;
            count++;
        }

        Column base(OreMaskLayer owner, World world, Column column, ChunkData data) {
            Column existing = base;
            if (existing != null) {
                return existing;
            }
            synchronized (this) {
                if (base != null) {
                    return base;
                }
                if (count == 0) {
                    base = column;
                    return column;
                }
                BaseChunk[] result = column.getChunks().clone();
                BaseChunk[] copies = new BaseChunk[result.length];
                int layers = owner.config.surfaceLayers();
                for (int i = 0; i < count; i++) {
                    int section = sections[i];
                    int pos = positions[i];
                    int lx = pos & 15;
                    int lz = (pos >> 4) & 15;
                    int y = ((minSectionY + section) << 4) | ((pos >> 8) & 15);
                    if (!OreRules.shouldHide(y, data.surfaceY(lx, lz), layers, false)) {
                        continue;
                    }
                    if (copies[section] == null) {
                        copies[section] = owner.copyCompact(result[section]);
                    }
                    int worldX = (chunkX << 4) | lx;
                    int worldZ = (chunkZ << 4) | lz;
                    copies[section].set(lx, (pos >> 8) & 15, lz,
                            owner.replacementFor(world, chunkX, chunkZ, worldX, y, worldZ));
                    owner.oresHidden.increment();
                }
                for (int i = 0; i < copies.length; i++) {
                    if (copies[i] != null) {
                        result[i] = copies[i];
                    }
                }
                base = ChunkMasker.rebuildColumn(column, result, column.getTileEntities());
                return base;
            }
        }

        Column reveal(OreMaskLayer owner, ChunkData data, Column base, PlayerVisibility visibility) {
            if (count == 0) {
                return base;
            }
            BaseChunk[] result = base.getChunks().clone();
            BaseChunk[] copies = new BaseChunk[result.length];
            int layers = owner.config.surfaceLayers();
            boolean any = false;
            for (int i = 0; i < count; i++) {
                int section = sections[i];
                int pos = positions[i];
                int lx = pos & 15;
                int lz = (pos >> 4) & 15;
                int y = ((minSectionY + section) << 4) | ((pos >> 8) & 15);
                if (!OreRules.shouldHide(y, data.surfaceY(lx, lz), layers, false)) {
                    continue;
                }
                int worldX = (chunkX << 4) | lx;
                int worldZ = (chunkZ << 4) | lz;
                if (!visibility.isVisible(worldX, y, worldZ)) {
                    continue;
                }
                if (copies[section] == null) {
                    copies[section] = owner.copyCompact(result[section]);
                }
                copies[section].set(lx, (pos >> 8) & 15, lz, states[i]);
                any = true;
            }
            if (!any) {
                return base;
            }
            for (int i = 0; i < copies.length; i++) {
                if (copies[i] != null) {
                    result[i] = copies[i];
                }
            }
            return ChunkMasker.rebuildColumn(base, result, base.getTileEntities());
        }
    }
}
