# AntiOre

Ray-traced ore hiding for **Paper 1.21.11**, built on [AntiCore](https://github.com/csgo228cheese-blip/AntiCore).

AntiOre replaces ores the player cannot actually see with surrounding rock **per player**. Ores in the
protected surface band, ores reached by AntiCore's line-of-sight ray tracing and the 3-block mining
backfill stay real. It is the ore module of the ServerDev stack and a **GPLv3** alternative to
Orebfuscator's ore pass.

Related: [AntiBaritone](https://github.com/csgo228cheese-blip/AntiBaritone) — Baritone and
pathfinding-automation detection on the same PacketEvents runtime (standalone; not part of the
visibility pipeline).
 [AntiHide](https://github.com/csgo228cheese-blip/AntiHide) - client mod and translation-filter detection on the same runtime (standalone).

## License and Orebfuscator

AntiOre is licensed under the **GNU General Public License v3.0** (see `LICENSE`). It is an
independent implementation, but it ports design and configuration semantics from
[Orebfuscator](https://github.com/Imprex-Development/orebfuscator) 5.6.2
(Copyright © Imprex-Development and contributors, GPLv3):

* weighted random replacement blocks with `min-y` / `max-y` and per-world lists
  (`replacements.random-blocks`, Orebfuscator `randomBlocks`);
* Orebfuscator-style layer obfuscation (`replacements.layer`, `layerObfuscation`);
* weighted multi-list merging per world/height.

See `NOTICE` for the attribution. AntiOre does **not** copy Orebfuscator's chunk/ProtocolLib engine:
visibility is per-player ray tracing from AntiCore, and all packets go through **PacketEvents**.
ProtocolLib is not used.

## Why not run Orebfuscator next to the stack?

Orebfuscator 5.6.2 uses ProtocolLib, which intercepts outbound chunk packets before PacketEvents.
AntiCore would cache Orebfuscator's decoy column as real terrain and corrupt surface/line-of-sight data.
AntiOre listens on the same PacketEvents pipeline as AntiCore, so the cache always contains real
terrain.

## How it works

* Registers an `OreMaskLayer` with AntiCore (order 100, so it sees the real column before AntiFreecam
  fills hidden terrain).
* Scans each chunk once for ore blocks using section palettes and caches the positions.
* Builds a player-independent base column with every hidden ore replaced by:
  * `fill-material` in `FILL` mode (stone/deepslate/netherrack/end stone or an explicit material), or
  * a deterministic weighted random block in `RANDOM` mode. The decoy is stable for a coordinate (or a
    chunk Y layer with `layer: true`), so resending a chunk never makes hidden ores flicker.
* Restores ores that are visible to the current player through AntiCore's visibility snapshot.
* Visible ores, ores in the top `surface-layers` blocks of their column and the 3-block backfill behind
  a visible surface are never replaced.
* Chunk resends after visibility or block changes are handled by AntiCore, including the forced resend
  when a player digs.

AntiFreecam also fills hidden terrain. When both are installed, AntiOre keeps visible ores real and is
otherwise a no-op; AntiOre is most useful when only ore hiding is wanted.

## Requirements

* Paper 1.21.11 (or a compatible fork)
* Java 21
* [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) 1.1.0
* PacketEvents 2.15.0

## Build

```bash
mvn clean package
```

The plugin is written to `target/AntiOre-2.0.0.jar`.

```bash
mvn test
```

## Install

1. Put `packetevents-spigot-2.15.0.jar`, `AntiCore-1.1.0.jar` and `AntiOre-2.0.0.jar` in `plugins/`.
2. Restart the server. `config.yml` is created on first start.
3. Remove Orebfuscator if it was hiding the same ores; two plugins rewriting ore blocks fight over the
   same chunk packet.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `surface-layers` | `5` | Top N blocks of each column are never replaced |
| `ores` | 19 vanilla ores | Material names treated as ores (all block states of each material) |
| `fill-material` | `AUTO` | FILL replacement; `AUTO` = deepslate below Y=0, stone above, netherrack/end stone by dimension |
| `replacements.mode` | `FILL` | `FILL` or `RANDOM` (weighted Orebfuscator-style decoys) |
| `replacements.layer` | `false` | RANDOM only: one decoy per chunk Y layer (`layerObfuscation`) |
| `replacements.random-blocks` | 4 lists | `name`, optional `worlds`, `min-y`, `max-y`, weighted `blocks` |
| `worlds.<name>` | `true` | Per-world switch |
| `debug` | `false` | Verbose logging |

`worlds` in a random-block list: omitted/empty or `["*"]` matches every world; otherwise world names
are matched case-insensitively. Overlapping lists for the same world and Y are merged and their weights
add up. If no list matches, `fill-material` is used as a fallback.

Example (`RANDOM` mode):

```yaml
replacements:
  mode: RANDOM
  layer: false
  random-blocks:
    - name: overworld-stone
      worlds: [world]
      min-y: -5
      max-y: 2031
      blocks:
        stone: 15
        diamond_ore: 10
        emerald_ore: 5
        gold_ore: 5
        iron_ore: 5
        copper_ore: 5
        coal_ore: 5
        lapis_ore: 5
        redstone_ore: 5
    - name: overworld-deepslate
      worlds: [world]
      min-y: -64
      max-y: -6
      blocks:
        deepslate: 15
        deepslate_diamond_ore: 10
        deepslate_emerald_ore: 5
        deepslate_gold_ore: 5
        deepslate_iron_ore: 5
        deepslate_copper_ore: 5
        deepslate_coal_ore: 5
        deepslate_lapis_ore: 5
        deepslate_redstone_ore: 5
```

With `layer: true` every block of the same Y layer in a chunk gets the same decoy; verify with a probe:
all ores at one Y level in a chunk show the same replacement, and the layer above/below can differ.

## Commands

| Command | Description |
|---|---|
| `/antiore status` | Cached chunks, chunks with ores, hidden ore count, replacement mode |
| `/antiore reload` | Reload config, rebuild caches, re-send the player neighbourhood |
| `/antiore debug` | Toggle verbose logging |

Permission: `antiore.admin`. Bypass: `antiore.bypass` (default `false`).

## License

GNU General Public License v3.0. See `LICENSE` and `NOTICE`.