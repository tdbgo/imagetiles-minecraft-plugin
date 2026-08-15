# ImageTiles

**English** · [한국어](README.ko.md)

ImageTiles turns a PNG or JPEG into a tiled map display inside Minecraft. The display exists only as packets: each player who comes close enough receives fake item-frame and map-pixel packets, and nothing is written into the world. ImageTiles spawns no persistent Bukkit item-frame entity, and no Minecraft world map saved-data is created through any ImageTiles path.

The practical effect is that a picture wall is not an entity problem. There is no item frame for a player to pop off with a snowball, no entity to tick, no chunk record to load, and nothing left behind in the world when the plugin is removed — placements live in ImageTiles' own files under `plugins/ImageTiles`. Because the display is drawn from packets, removing a placement is one command and leaves no debris.

Players need no client mod, resource pack, or proxy plugin. Sources can be local files you drop into a folder or an HTTPS URL that ImageTiles fetches exactly once and then keeps as a local copy, so restarts and cache rebuilds never call back out to the network.

Version-specific packet work is delegated to [BKCommonLib](https://www.spigotmc.org/resources/bkcommonlib.39590/), which is a required dependency. ImageTiles itself links to no CraftBukkit or NMS package.

## Requirements

| Item | Requirement |
|---|---|
| Server | Bukkit-compatible server, such as Spigot or Paper |
| Minecraft | 1.12.2 through 26.2 (see [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md)) |
| Java | Whatever your server needs; ImageTiles ships Java 8 bytecode |
| Required plugin | A BKCommonLib build compatible with the selected server; 2.0.2 is the compile and qualification baseline |
| Client | Vanilla. No mod, resource pack, or client install |

The plugin declares `org.xerial:sqlite-jdbc:3.50.3.0` as a runtime library. It is used only to read a legacy CustomImages SQLite file during the optional one-shot migration described below. ImageTiles does not connect to a remote database and does not use SQLite for its own storage. On server versions that support `plugin.yml` libraries, the server may download this dependency from Maven Central the first time ImageTiles starts; it is not bundled in the ImageTiles JAR.

## Installation

1. Install the BKCommonLib build intended for your Minecraft server and confirm it enables.
2. Build ImageTiles with `./gradlew build` (or `gradlew.bat build` on Windows), then copy `build/libs/ImageTiles-0.3.0-SNAPSHOT.jar` into `plugins/`. No binary release has been published yet.
3. Start the server once. ImageTiles creates `plugins/ImageTiles` with `config.yml`, the `lang/` bundles, and its data directories.
4. Stop the server, review `config.yml`, and start again — or edit and restart later; ImageTiles reads its configuration at enable time.

## Five-minute quick start

```text
1. Put picture.png into plugins/ImageTiles/images
2. /image create lobby-banner picture.png --size 6x3 --fit contain
3. /image list          (wait for the state to read "ready")
4. /image place lobby-banner 5
5. Look at the wall in front of you
```

`--size 6x3` means six tiles wide and three tiles tall. One tile is 128×128 map pixels, so that display is 768×384 map pixels. To remove it, run `/image placements`, copy the short ID, and run `/image unplace <ID>`.

## Images: input, creation, placement, removal

### Getting an image in

**Local files.** Put `.png`, `.jpg`, or `.jpeg` files into `plugins/ImageTiles/images`. Subfolders work as long as the resolved path stays inside that directory. Filenames containing spaces are accepted — type the name as-is and ImageTiles rejoins the argument tokens:

```text
/image create city-logo city logo.png --size 3x2
```

The file extension and the actual decoded format must agree; a `.png` holding JPEG bytes is rejected.

**URL imports.** Pass an `http(s)://` URL instead of a filename. This needs the separate `imagetiles.create.url` permission.

```text
/image create transit-map https://example.org/transit.png --size 12x8
```

The URL is fetched **once** into `plugins/ImageTiles/imports` and a local copy is kept from then on. Restarts, cache rebuilds, and re-renders read that local copy instead of contacting the origin again. HTTPS is the default and plain HTTP requires an explicit opt-in (`imports.allow-http`). Every request and every redirect re-resolves its destination and refuses loopback, private, link-local and other reserved address ranges; redirect count, URL length, connect time, read time, total fetch time, and received bytes are all bounded. Query strings are never logged, echoed, or persisted — stored metadata keeps the scheme, host, port, and path with a `[query hidden]` marker — because a signed URL can carry a credential.

### Sizing and fitting

Omit `--size` (or pass `--size auto`) and ImageTiles keeps the source's natural map-tile resolution, up to the configured limits. Pass `--size WIDTHxHEIGHT` to fix the grid explicitly.

`--fit` controls how the source maps into that grid:

| Mode | Behavior |
|---|---|
| `contain` | Fits the whole image inside the grid, preserving aspect ratio (default) |
| `cover` | Fills the grid, preserving aspect ratio, cropping the overflow |
| `stretch` | Distorts the image to exactly fill the grid |

Decoding, resizing, palette conversion, and persistence run off the server thread. The command returns immediately and confirms when the image is ready.

### Placing and removing

```text
/image place <name> [distance] [auto|north|south|east|west|up|down]
```

`auto` snaps the display to the cardinal direction you are facing and centers it in front of your view. `up` places on the floor, `down` places on the ceiling; **both require Minecraft 1.13 or newer** and are rejected with a message on 1.12. The distance defaults to `display.default-placement-distance` and is capped by `display.max-placement-distance`.

A placement stores only its world, anchor coordinates, facing, rotation, and image reference. No backing block, physical frame, or world edit is required. `/image placements` lists saved placements with their short IDs, and `/image unplace <ID>` removes one. `/image delete <name>` removes an image definition and is refused while any placement still uses it.

Pixels are paced per player rather than dumped at once: the default `display.map-packets-per-tick: 64` is roughly 1 MiB of raw palette bytes per player per tick, so a 256-tile wall completes in about four ticks. Nothing is dropped — a failed packet stays first in the queue for retry, and `-1` restores unlimited bursts if you prefer them.

## Commands and permissions

Base command `/image`, aliases `/imagetiles` and `/itiles`.

| Command | Purpose | Permission |
|---|---|---|
| `/image` or `/image help` | Show the command list | `imagetiles.use` |
| `/image create <name> <file or URL> [--size auto\|WIDTHxHEIGHT] [--fit contain\|cover\|stretch]` | Create an image (player only) | `imagetiles.create`, plus `imagetiles.create.url` for URLs |
| `/image list` | List registered images and their ready/loading state | `imagetiles.use` |
| `/image info <name>` | Show grid, pixel size, source, fit, creator | `imagetiles.use` |
| `/image place <name> [distance] [auto\|north\|south\|east\|west\|up\|down]` | Place a virtual display (player only) | `imagetiles.place` |
| `/image placements` | List saved placements with short IDs | `imagetiles.place` |
| `/image unplace <ID>` | Remove one placement | `imagetiles.unplace` |
| `/image delete <name>` | Remove an image definition | `imagetiles.delete` |
| `/image give <name>` | Print the virtual-only policy notice | `imagetiles.give` |
| `/image language` | Show the detected message locale and available locales | `imagetiles.use` |

`imagetiles.use` defaults to **true**; every other node defaults to **op**. `imagetiles.admin` is a parent node granting all of the above.

`/image give` never creates or grants a physical map item. It is kept only so that operators migrating from a plugin with a `give` command receive an explanation instead of an unknown-command error.

Image names may contain letters, numbers, dots, underscores, and hyphens, 1–64 characters. The older `--width` / `--height` option pair is still parsed for command compatibility but is intentionally absent from help and tab completion; use `--size`.

## Configuration, storage, and network behavior

`config.yml` sections and their shipped defaults:

**`language`** — `default: ko_KR`, `fallback: en_US`, `use-player-locale: true`. Korean and English bundles ship with the plugin; any extra `lang/<locale>.yml` you add is discovered automatically. Existing customized language files are not overwritten on upgrade, and newly added core messages fall back to the bundled translation.

**`generation`** — `default-fit: contain`, `max-file-size-mib: 64`, `max-source-pixels: 64000000`, `max-columns: 32`, `max-rows: 32`, `max-tiles: 256`, `worker-queue-size: 4`. These are deliberately generous safeguards, **not** unlimited. A source file over 64 MiB, a source over 64 million decoded pixels, or a grid beyond 32×32 or 256 total tiles is rejected until you raise the limit. Grid limits can be raised in `config.yml` up to an implementation ceiling of 1024, and `max-tiles` is automatically clamped down to `max-columns × max-rows` when that product is smaller.

**`imports`** — `enabled: true`, `allow-http: false`, `max-redirects: 3`, `connect-timeout-ms: 5000`, `read-timeout-ms: 15000`, `total-timeout-ms: 30000`, `max-url-length: 2048`.

**`display`** — `default-placement-distance: 4`, `max-placement-distance: 32`, `show-distance: 64`, `hide-distance: 80`, `refresh-interval-ticks: 10`, `map-packets-per-tick: 64`. Separate show and hide distances prevent churn at the visibility boundary.

**`migration.custom-images`** — `mode: off`, `database: ../Images/images.db`. See the next section. The database path is resolved inside the server's `plugins` directory, not relative to an arbitrary filesystem location.

### What lives on disk

Everything ImageTiles persists stays under `plugins/ImageTiles`:

| Path | Contents |
|---|---|
| `images/` | Your PNG/JPEG source files (operator-owned) |
| `imports/` | One-time URL downloads, named by content hash (plugin-owned) |
| `cache/*.tiles` | Compressed, checksummed, content-addressed rendered pixels |
| `data.yml` | Image metadata and virtual map IDs — never pixel data |
| `placements.yml` | Placement metadata |
| `config.yml`, `lang/` | Configuration and message bundles |
| `customimages-migration.yml` | Legacy migration marker, written only if you run a migration |

ImageTiles creates no `.dat` file. No `world/data/map_*.dat`, no `idcounts.dat`, no chunk or entity record. A build gate fails the build if map-creation, map-renderer, or map-item APIs are reintroduced into production source. Files left behind by an older plugin are neither read as ImageTiles storage nor deleted automatically.

Byte-identical rendered output is stored once, even across different image names or source encodings, and identical downloads share one imported file. Derived caches and imports are pruned only after no committed record and no in-flight creation references them. Local source files are never deleted by ImageTiles — `/image delete` removes the definition, not your file.

Total plugin-folder size is therefore your source files plus a compact derived cache plus small metadata. See [docs/STORAGE.md](docs/STORAGE.md) for the format details and a read-only corpus measurement.

### Network behavior

The only outbound network activity initiated by ImageTiles code is the one-time URL import you explicitly request with `/image create <name> <URL>`. It contacts no telemetry, update, or license endpoint. Set `imports.enabled: false` to disable that feature. Separately, a compatible server may resolve the declared SQLite JDBC library from Maven Central during first startup; dependency resolution is performed by the server, not by ImageTiles' importer.

## Upgrades and migration

**Upgrading ImageTiles.** Replace the JAR and restart. Data files carry a schema version and are upgraded in place: older records are read through backward-compatible defaults, legacy records containing physical map IDs are reassigned virtual IDs and atomically rewritten before services start, and version 1 raw caches are rewritten into the compact format. Your customized `config.yml` and language files are preserved.

**Migrating from Images / CustomImages 2.5.x.** ImageTiles can import a legacy `images.db` once. Set `migration.custom-images.mode`:

- `off` (default) — nothing happens and the database is never opened.
- `dry-run` — reads and validates every serialized row, reports counts and the source hash in the log, and changes no ImageTiles data.
- `apply` — writes the imported images and placements.

The configured database path must resolve inside your `plugins` directory. `apply` is accepted only when ImageTiles has no existing images and no existing placements, the source database is read but never modified, and a completion marker is written so the same source is not imported twice. Legacy rows carry their own rendered tiles, so a migration can restore displays even when the original source image files are gone; imported records are recorded as legacy sources with `stretch` fit. Run `dry-run` first, and back up both plugin folders before `apply`.

## Limitations

- **Frame border on 1.12–1.15.** ImageTiles applies invisible-frame metadata only on its Minecraft 1.16+ packet path. On vanilla clients from 1.12 through 1.15 the packet-only backing frame can remain visible around the image. There is still no real entity on the server.
- **Floor and ceiling need 1.13+.** `up` and `down` placements are rejected on 1.12.
- **Automatic SQLite library resolution is a newer server feature.** Core image display does not use SQLite, but the optional legacy database migration needs SQLite JDBC. Servers that predate `plugin.yml` library support do not download it automatically; perform the migration on a compatible server that supports declared libraries.
- **PNG and JPEG only.** No GIF, WebP, animation, or video.
- **Defaults are bounded.** 64 MiB, 64 million source pixels, 32 columns, 32 rows, 256 tiles per image out of the box; the implementation ceiling for grid limits is 1024.
- **Display only.** Images are not interactive — no click handling, cursors, or map markers.
- **Testing evidence is not full visual coverage.** Compile gates and clientless tests are described in [docs/TESTING.md](docs/TESTING.md); a matching-client visual check on every supported version has not been performed.

## Troubleshooting

**Plugin does not enable.** Check that BKCommonLib loaded first. A configuration value outside its allowed range also disables ImageTiles with an explicit log message.

**Legacy migration reports that no SQLite driver is available.** The server did not resolve the declared SQLite JDBC library. This commonly affects old server loaders; run the one-shot migration on a compatible server with declared-library support.

**`No image named ... exists`.** Names are checked case-insensitively against registered images — confirm with `/image list`.

**`... is still loading`.** Creation is asynchronous. Wait for `/image list` to show `ready`.

**Create fails on a local file.** Confirm the file is in `plugins/ImageTiles/images`, has a `.png`/`.jpg`/`.jpeg` extension matching its real contents, and is within the file-size and pixel limits.

**URL import fails.** Verify `imports.enabled`, that you hold `imagetiles.create.url`, that the URL is HTTPS (or that `allow-http` is on), and that the host is a public address — private and loopback destinations are refused by design. Timeouts and byte limits are in `config.yml`.

**`The requested tile dimensions exceed the configured limits`.** Lower `--size` or raise the `generation` limits.

**`Floor and ceiling images require Minecraft 1.13 or newer`.** Use a cardinal direction on 1.12.

**Image renders but the frame border shows.** Expected on clients 1.12–1.15; see Limitations.

**A large wall paints in visibly.** That is the per-player pacing. Raise `display.map-packets-per-tick` or set `-1` for unlimited bursts.

## Support and license

ImageTiles by PLAYCITY BLOCK.

ImageTiles is licensed under the [MIT License](LICENSE). Included and referenced third-party components are documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Source and issue tracking are hosted on [GitHub](https://github.com/tdbgo/imagetiles-minecraft-plugin). Use [GitHub Issues](https://github.com/tdbgo/imagetiles-minecraft-plugin/issues) for reproducible bugs and compatibility reports. No binary release or separate support channel has been published yet. Build from source with:

```powershell
.\gradlew.bat clean build --console=plain
```

The JAR is written to `build/libs`. `check` verifies Java 8 bytecode, rejects physical-map creation and rendering APIs, recompiles production sources against every configured compatibility API, and checks the JAR's license notices and external-dependency boundaries.

Further documentation: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) · [docs/STORAGE.md](docs/STORAGE.md) · [docs/TESTING.md](docs/TESTING.md)
