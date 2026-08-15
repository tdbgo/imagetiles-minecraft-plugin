# Storage and compaction

ImageTiles separates three kinds of data:

1. Operator-owned PNG/JPEG source files in `plugins/ImageTiles/images`, plus one-time URL imports in `plugins/ImageTiles/imports`.
2. Small image metadata in `data.yml` and placement metadata in `placements.yml`.
3. Derived Minecraft palette pixels in `cache/*.tiles`.

Placements reference an image key and never duplicate pixel data. Cache filenames are SHA-256 identifiers derived from the rendered grid and pixel bytes, so byte-identical output shares one cache file across image names and source encodings.

URL imports are also content-addressed by the downloaded bytes. The complete fetch URL is used only in memory for the initial request; persisted display metadata contains the scheme, host, port, path, and a `[query hidden]` marker. Restarts and palette-cache rebuilds use the imported file and do not contact the origin. After a metadata commit removes the last reference, the corresponding imported file can be pruned. Local files remain operator-owned and are never pruned.

## Map-ID storage

- New images receive stable virtual IDs; creation and packet-only placement do not create Bukkit maps or `world/data/map_*.dat` files.
- On legacy short-ID servers, new virtual IDs are allocated downward from `32767` to `16384`. Modern int-ID servers allocate downward from `2000000000` to `1900000000`.
- Saved IDs are never reused during the same plugin session, preventing a client from showing stale pixels cached under a deleted image's ID.
- Upgrading a legacy server preserves its existing short virtual IDs while future IDs use the modern range. Downgrading data containing modern int IDs to a short-ID server is rejected at startup instead of truncating IDs.
- Schema 1 records without an ID mode are recognized only for migration. Before services start, every such record receives new virtual IDs and `data.yml` is atomically rewritten. Schema 5 adds explicit `source-type` and `source-file` fields; older records default to local sources without needing a destructive migration.
- `/image give` is an inert policy-notice command retained for command compatibility. It does not touch inventory state and cannot allocate a map.
- ImageTiles never creates `world/data/map_*.dat` or equivalent physical-map saved-data. Files left by an older plugin/version are not automatically deleted because they may be referenced elsewhere.

## Cache format

- Format v2 stores one bounded DEFLATE stream with its raw length and CRC32.
- The filename content hash is verified after decompression.
- A corrupt, truncated, oversized, trailing, or path-escaping cache is rejected.
- Format v1 raw tile files remain readable. At startup they are written to a new v2 content-addressed file, metadata is atomically committed, and only then can the old file be pruned.
- In-flight creations hold reference counts. A failed or deleted image cannot prune a cache still needed by another concurrent creation or committed image.
- Files not matching the strict cache/temp filename patterns are never removed by cache pruning.

## URL import safety

- HTTPS is required by default. `file:`, `jar:`, `data:`, FTP, credential-bearing URLs, and URL fragments are rejected.
- Every initial request and redirect resolves its host again and rejects loopback, private, link-local, multicast, documentation, carrier-grade NAT, and other reserved addresses. The socket is connected to the validated address while TLS still verifies the requested hostname.
- Redirects, URL length, connection time, read time, received bytes, decoded source pixels, output columns/rows, and total tile count are bounded by configuration.
- The default total fetch deadline is 30 seconds across redirects; a peer cannot keep the single import worker occupied indefinitely by sending one byte just before each per-read timeout.
- HTTP body compression is not accepted, and the actual streamed byte count is enforced even when `Content-Length` is absent or false.
- The download is written to a plugin-owned temporary file, validated by image signature and the normal ImageIO dimension checks, then atomically moved to its SHA-256 filename.
- Full URLs and query strings are not logged, echoed, or persisted. URL imports have the separate `imagetiles.create.url` permission.

## Read-only corpus measurement

Measured on 2026-08-13 against a read-only 62-file PNG/JPEG migration corpus. ImageTiles used its automatic grid calculation, `contain` fitting, and the Minecraft 1.12.2 palette path. The source directory and database were not modified.

| Data | Bytes |
|---|---:|
| Source PNG/JPEG files | 3,645,561 |
| Uncompressed generated palette tiles | 15,712,256 |
| ImageTiles v2 cache | 1,691,239 |
| Existing Custom Images `images.db` | 22,351,872 |

For this corpus, v2 used 10.8% of the uncompressed tile size and 7.6% of the existing database file size. This is a workload measurement, not a universal ratio: noisy photographic pixels, chosen grid dimensions, Minecraft palette versions, and duplicate rendered content all affect the result. Source files are retained separately and are not included in the ImageTiles cache number.

The 2026-08-16 legacy-database fixture run independently decoded 83 placements containing 1,351 tiles, including an `UP` placement. The migrated output deduplicated to 47 cache files totaling 1,702,990 bytes, compared with the 22,351,872-byte read-only source database. The test then read every generated cache back, verified that no `.dat` file existed, and discarded the temporary output. This is also a corpus result rather than a promised compression ratio.

The ImageTiles cache measurement excludes Minecraft world map files because ImageTiles has no physical-map creation path. Its own persistent files remain the two YAML metadata files and content-addressed `.tiles` cache described above.
