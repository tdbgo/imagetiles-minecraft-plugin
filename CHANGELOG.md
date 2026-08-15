# Changelog

This file describes work in progress. **No version of ImageTiles has been published or released yet.** The entry below documents the state of the current development build and is a release-description draft, not a shipped release announcement.

Versions follow the `MAJOR.MINOR.PATCH` shape. Dates are omitted for unreleased work.

## 0.3.0-SNAPSHOT — in development

Current development build. Version string comes from the Gradle build (`0.3.0-SNAPSHOT`); the produced artifact is `build/libs/ImageTiles-0.3.0-SNAPSHOT.jar`.

### Display and placement

- Placement accepts an explicit direction: `/image place <name> [distance] [auto|north|south|east|west|up|down]`. `auto` keeps the previous behavior of snapping to the direction the player faces and centering the display in front of their view.
- `up` places the image on the floor and `down` places it on the ceiling. Both require Minecraft 1.13 or newer and are refused with a clear message on 1.12.
- Help output was updated to a new message key set that documents the direction argument and the 1.13+ requirement. Existing customized language files are not overwritten; newly introduced core messages fall back to the bundled translation.
- ImageTiles applies invisible-frame metadata on its Minecraft 1.16+ packet path. Vanilla clients on 1.12 through 1.15 may still show the packet-only backing frame border.

### Legacy Images / CustomImages 2.5.x migration

- New one-shot, journaled importer for a legacy `images.db`, configured under `migration.custom-images` with `mode: off | dry-run | apply` and a `database` path that defaults to `../Images/images.db`.
- The configured database path must resolve inside the server's `plugins` directory; anything outside is rejected at startup.
- `dry-run` reads and validates every serialized row, logs row count, tile count, source byte size, and source SHA-256, and changes no ImageTiles data.
- `apply` is accepted only when ImageTiles holds no existing images and no existing placements. The source database is read and never modified.
- A `customimages-migration.yml` marker records the applying/complete status together with the source hash and counts, so a completed source is not imported twice.
- Legacy rows carry their own rendered tiles, so a migration can restore displays even when the original source image files are gone. Imported records are stored as legacy sources with `stretch` fit and receive freshly allocated virtual map IDs.
- Reading the legacy database uses the declared `org.xerial:sqlite-jdbc` runtime library and a restricted deserialization path. ImageTiles connects to no remote database and does not use SQLite for its own storage.

### Build and verification

- Plugin descriptor declares `api-version: 1.13`, `depend: [BKCommonLib]`, and the `sqlite-jdbc` runtime library.
- The compatibility compile matrix covers 14 API generations from Spigot 1.13.2 through Paper 26.2, in addition to the Spigot 1.12.2 production baseline.
- `check` runs the compatibility compiles, `verifyJava8Bytecode` (rejects class files above major version 52), and `verifyVirtualOnlyMapStorage` (fails the build if Bukkit map creation, map rendering, physical map-item metadata, or legacy materialization tokens reappear in production source).
- The project is licensed under MIT. Modified legacy serialization compatibility classes retain the Andavin/Images MIT notice, and the JAR includes the project license plus third-party notices.
- `verifyDistributionMetadata` rejects bundled Bukkit/Paper, BKCommonLib, or SQLite JDBC classes and checks that required license and notice files are present in the JAR.

### Verification status for this build

- Unit and model tests: 71 tests across 27 suites executed with 0 failures, 0 errors, and 0 skipped.
- Compatibility gate: production sources compiled against all 14 configured compatibility APIs.
- Production artifact: Java 8 bytecode, verified by the bytecode gate.
- **Not verified for this build:** matching-client visual confirmation on every supported Minecraft version. Compile gates and clientless tests prove packet construction, queue completeness, retry safety, and lifecycle invariants; they do not prove that each vanilla client renders every packet correctly. See [docs/TESTING.md](docs/TESTING.md) for what the clientless scenarios can and cannot show.

## Earlier development builds

These were internal development milestones, not published releases. They are summarized here for continuity; the details recorded during their qualification runs remain in [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

### 0.2.1-SNAPSHOT

- Player-scoped map-pixel pacing. `display.map-packets-per-tick` defaults to 64 (about 1 MiB of raw palette bytes per player per tick), so a 256-tile display completes in roughly four ticks. Accepted work is never dropped: a failed send stays first in the queue for retry, and `-1` restores unlimited bursts.
- Deterministic clientless coverage for shared placements, partial drains, visibility exits, send failures, and session resets.

### 0.2.0-SNAPSHOT

- One-time URL imports into content-addressed `plugins/ImageTiles/imports` storage, gated by the separate `imagetiles.create.url` permission. HTTPS by default, HTTP only when explicitly enabled, with destination re-validation on every request and redirect, bounded redirects/time/bytes, and query strings excluded from logs and persisted metadata.
- Schema 5 source metadata with backward-compatible defaults for older records.
- Header-first image inspection and output-aware decoder subsampling for large sources.

### 0.1.x-SNAPSHOT

- Initial packet-only virtual item-frame and map display built on BKCommonLib.
- Local PNG/JPEG loading from `plugins/ImageTiles/images`, automatic or explicit tile sizing, and `contain`/`cover`/`stretch` fitting.
- Persistent virtual map IDs, compressed content-addressed `.tiles` cache, and YAML image/placement metadata under `plugins/ImageTiles`.
- Korean and English message bundles with automatic player-locale selection.
