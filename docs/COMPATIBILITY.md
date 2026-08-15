# Compatibility policy

## Supported target

ImageTiles targets Minecraft 1.12.2 through Paper 26.2. Production classes remain Java 8 bytecode. A successful API compilation proves that ImageTiles does not accidentally link to methods missing from that API generation; it is not a substitute for starting a real server and joining with a matching client.

## Compile matrix

The following matrix passed again for the 0.3.0-SNAPSHOT source on 2026-08-16:

| Minecraft API | Compile API | Java API used by gate | Result |
|---|---|---:|---|
| 1.12.2 | Spigot | 8 | Pass (production baseline) |
| 1.13.2 | Spigot | 8 | Pass |
| 1.15.2 | Spigot | 8 | Pass |
| 1.16.5 | Spigot | 16 | Pass |
| 1.17.1 | Paper | 17 | Pass |
| 1.18.2 | Paper | 17 | Pass |
| 1.19.4 | Paper | 17 | Pass |
| 1.20.4 | Paper | 21 | Pass |
| 1.20.6 | Paper | 21 | Pass |
| 1.21.1 | Paper | 21 | Pass |
| 1.21.4 | Paper | 21 | Pass |
| 1.21.8 | Paper | 21 | Pass |
| 1.21.11 | Paper | 21 | Pass |
| 26.1.2 | Paper | 25 | Pass |
| 26.2 | Paper | 25 | Pass |

The Java column follows the class-library level required by each target API. The distributable production compile is independently forced to `--release 8`, and `verifyJava8Bytecode` rejects class files newer than major version 52.

## Runtime evidence

Earlier qualification JARs were started with BKCommonLib 2.0.2 build 2034 in isolated Paper directories. Every row below reached the ImageTiles enabled message, constructed the virtual spawn/metadata/map/destroy packet families during startup, and disabled cleanly. This table is historical runtime evidence, not a claim that the current 0.3.0-SNAPSHOT JAR received a matching-client test on every row.

| Minecraft | Paper build | Test JVM | Result |
|---|---:|---:|---|
| 1.12.2 | 1620 | 17 | Pass |
| 1.16.5 | 794 | 16 | Pass |
| 1.20.6 | 151 | 21 | Pass |
| 1.21.8 | 60 | 21 | Pass |
| 1.21.11 | 127 | 21 | Pass |
| 26.2 | 111 | 25 | Pass |

The production JAR is Java 8 bytecode, but a Java 8 JVM was not installed on the test host; the 1.12.2 runtime smoke therefore used Java 17. A matching-client visual and reconnect test remains required before a stable 1.0 release because a startup smoke can validate packet construction but cannot prove client rendering.

After the virtual-only policy was introduced, the 1.12.2 and 26.2 endpoint tests were rerun with the same BKCommonLib build and a seeded schema 1 physical-map record. Both atomically migrated that record to schema 4 virtual IDs, registered their reserved ranges, constructed the packet families, enabled and disabled cleanly, and produced neither `map_*.dat` nor `idcounts.dat`. The inert `/image give` policy response was also exercised on 26.2. A matching-client visual test is still required; physical materialization no longer exists.

ImageTiles 0.2.0-SNAPSHOT was subsequently started and stopped cleanly on the 1.12.2 and 26.2 endpoints after URL imports, schema 5 source metadata, and large-image decoder subsampling were added. Both endpoints read the existing schema 4 fixture through the backward-compatible local-source defaults and again produced zero `map_*.dat` or `idcounts.dat` files. The schema 1-to-5 rewrite is covered separately by the storage regression suite. On the 26.2 fixture, BKCommonLib's own palette initialization exceeded a deliberately undersized 512 MiB heap; the qualified run used a 2 GiB maximum heap.

ImageTiles 0.2.1-SNAPSHOT added player-scoped map-pixel pacing and was then started and stopped cleanly from the checksum-identical final JAR on the 1.12.2 and 26.2 endpoint fixtures. The current 0.3.0-SNAPSHOT check executes 71 tests across 27 suites, including the 256-tile/four-tick delivery case, a deterministic 10,000-operation model of shared placements, partial drains, visibility exits, failures, and session resets, and the floor/ceiling and legacy-migration logic added after 0.2.1. These tests replace manual clients for deterministic queue and lifecycle logic, but not for final visual/protocol confirmation. The 0.2.1 endpoint runs produced zero `map_*.dat` or `idcounts.dat` files.

Build and compatibility tasks operate only on generated build outputs and isolated fixtures; they do not deploy a plugin or control a server.

## Virtual display rules

1. No Bukkit item frame is spawned and no world or chunk data is modified.
2. BKCommonLib emits a fake item-frame spawn packet, item metadata, and map-pixel packet per visible tile.
3. Entity IDs exist only in an individual player's client session and are destroyed when the placement leaves view.
4. Candidate placements are selected by a per-world 16-block spatial index with separate show/hide distances to avoid boundary churn.
5. Pixel payloads are de-duplicated once per map ID per player session and delivered through an ordered, non-dropping queue. The default 64-packet tick budget completes a 256-tile image in four ticks; `-1` explicitly restores unlimited bursts.
6. Virtual map IDs are registered as reserved with BKCommonLib, and ImageTiles' own metadata/map packets bypass BKCommonLib's outgoing-map listener so they are not reclassified as physical maps.
7. The Minecraft 1.16+ packet path receives invisible-frame metadata. Clients on 1.12-1.15 may show the packet-only frame border.
8. No command or restoration path allocates a Bukkit `MapView`, attaches a `MapRenderer`, or creates a physical map item. `/image give` reports this policy without changing world or inventory state.

## Engineering rules

1. Bukkit 1.12.2 remains the compile-time production baseline.
2. Direct NMS and CraftBukkit implementation imports are prohibited.
3. Version-sensitive packet translation is delegated to BKCommonLib; the map API descriptor check in `BukkitCompatibility` is read-only and exists only to select a safe virtual ID range and avoid collisions.
4. Heavy file and image work never runs on the server thread.
5. Bukkit world, map, inventory, scheduler, and packet-session state is touched only on the server thread.
6. Image and placement YAML writes use temporary files and atomic replacement when the filesystem supports it.
7. Rendered map pixels use a checksummed, content-addressed DEFLATE cache. URL originals use separate content-addressed import storage. Legacy raw caches are migrated atomically, and cache/import files are pruned only after committed metadata and in-flight work no longer reference them.
8. Legacy short-ID servers allocate virtual IDs only from `16384..32767`; modern servers use `1900000000..2000000000`. Legacy-to-modern upgrades preserve saved IDs, while a modern-to-legacy data downgrade fails closed when an ID cannot fit in a signed short.
9. `verifyVirtualOnlyMapStorage` fails the build if production source reintroduces Bukkit map creation, map rendering, physical-map item metadata, or legacy materialization state.
10. HTTP, DNS, TLS, file download, image decode, resize, palette conversion, compression, and YAML persistence run only on the bounded image worker; Bukkit and packet-session state remains on the server thread.
11. Map-pixel pacing never rejects an accepted placement. A failed send remains queued for delayed retry, while session reset makes every required map eligible for retransmission.
