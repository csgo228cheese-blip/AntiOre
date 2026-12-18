# AntiOre

Ray-traced ore hiding for **Paper 1.21.11**, built on [AntiCore](https://github.com/csgo228cheese-blip/AntiCore).

AntiOre replaces ores the player cannot actually see with the surrounding rock. Ores in the protected
surface band and ores reached by AntiCore's line-of-sight ray tracing stay real. It is the ore module
of the ServerDev stack and an MIT-licensed replacement for Orebfuscator's ore pass.

## Why not fork Orebfuscator?

Orebfuscator 5.6.2 has no general ray-tracing or per-player terrain visibility: it decides by 6-neighbour
occlusion in real chunk data, caches the result per chunk and has only a narrow optional ray check inside
its proximity hider. It is also GPLv3. AntiOre is written from scratch (MIT) and consumes the shared
AntiCore visibility snapshot, so ores follow the same ray-traced line of sight as AntiFreecam's terrain.

## How it works

* Registers an `OreMaskLayer` with AntiCore (order 100, so it sees the real column before AntiFreecam
  fills hidden terrain).
* Scans each chunk once for ore blocks using section palettes (sections without an ore palette entry
  are skipped without touching their 4096 blocks) and caches the ore positions.
* Builds a player-independent base column with every hidden ore replaced by stone/deepslate (or
  netherrack / end stone in those dimensions), then restores ores that are visible to the current player.
* Visible ores and ores in the top `surface-layers` blocks of their column are never replaced.
* Chunk resends after visibility changes are handled by AntiCore, using the same layer.

When AntiFreecam is also installed it fills all hidden blocks anyway; AntiOre then keeps visible ores
real and is otherwise a no-op. AntiOre is most useful on servers that want ore hiding without full
terrain masking.

## Requirements

* Paper 1.21.11 (or a compatible fork)
* Java 21
* [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) 1.0.0
* PacketEvents 2.15.0

## Build

```bash
mvn clean package
```

The plugin is written to `target/AntiOre-1.0.0.jar`.

```bash
mvn test
```

## Install

1. Put `packetevents-spigot-2.15.0.jar`, `AntiCore-1.0.2.jar` and `AntiOre-1.0.0.jar` in `plugins/`.
2. Restart the server. `config.yml` is created on first start.
3. Remove Orebfuscator if it was hiding the same ores; two plugins rewriting ore blocks fight over the
   same chunk packet. AntiOre does not use ProtocolLib.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `surface-layers` | `5` | Top N blocks of each column are never replaced |
| `ores` | 19 vanilla ores | Material names treated as ores (all block states of each material) |
| `fill-material` | `AUTO` | Replacement material; `AUTO` = deepslate below Y=0, stone above, netherrack in the nether, end stone in the end |
| `worlds.<name>` | `true` | Per-world switch |
| `debug` | `false` | Verbose logging |

## Commands

| Command | Description |
|---|---|
| `/antiore status` | Cached chunks, chunks with ores, hidden ore count |
| `/antiore reload` | Reload config, rebuild caches and re-send the player neighbourhood |
| `/antiore debug` | Toggle verbose logging |

Permission: `antiore.admin`. Bypass: `antiore.bypass` (default `false`).

## License

MIT


