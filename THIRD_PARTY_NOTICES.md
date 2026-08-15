# Third-Party Notices

ImageTiles project-authored source code and documentation are licensed under the MIT License in `LICENSE`. That license does not replace or relicense the third-party components below.

## Code included in the ImageTiles JAR

| Component | Included code | License and preserved notice |
|---|---|---|
| Andavin/Images | Modified, behavior-free compatibility representations of the Images 2.5.x serialized `CustomImage` and `CustomImageSection` data, plus the matching serialized-location reader | MIT; Copyright (c) 2020 Mark; `META-INF/licenses/ImageTiles/MIT-Andavin-Images.txt` |

The compatibility classes retain the historical `com.andavin.images.image` names because Java serialization uses class names and field layouts as part of the stored format. Their purpose is limited to reading an operator-selected legacy `images.db`. No other Andavin/Images source file is included in ImageTiles.

Upstream source audited at commit `338e6b04d0d25835bad0c364dad96d8e5ab8ab68`:
<https://github.com/Andavin/Images/tree/338e6b04d0d25835bad0c364dad96d8e5ab8ab68>

## Runtime dependencies not bundled in the ImageTiles JAR

| Component | Version | Purpose | Delivery | License |
|---|---:|---|---|---|
| BKCommonLib | 2.0.2 compile baseline | Required packet compatibility layer | Installed separately as a server plugin | MIT, with additional notices in the BKCommonLib distribution |
| Xerial SQLite JDBC | 3.50.3.0 | Reads an optional legacy SQLite database during one-shot migration | Declared in `plugin.yml` for server-managed resolution | Apache-2.0; contains legacy Zentus portions under BSD-2-Clause |
| SQLite | Included in the SQLite JDBC artifact | Local SQLite engine for the optional migration | Part of the separately resolved SQLite JDBC artifact | Public domain |

ImageTiles does not shade or copy BKCommonLib or SQLite JDBC classes into its JAR. SQLite JDBC is not used for ImageTiles' own persistence and is not a remote database client in this project.

## Compile, test, and build dependencies

| Component | Scope | Included in the ImageTiles JAR | License |
|---|---|---|---|
| Bukkit / Spigot API | Production baseline and compatibility compile gates | No | See the upstream repository license and per-file notices |
| Paper API | Compatibility compile gates | No | See the upstream repository license and per-file notices |
| JetBrains Java Annotations 26.0.2 | Compatibility compile-only | No | Apache-2.0 |
| JUnit 5.12.2 | Test only | No | EPL-2.0 |
| Gradle Wrapper / Gradle 8.10.2 | Build bootstrap and build tool | No plugin runtime code | Apache-2.0 |

## Exact upstream sources

- Andavin/Images: <https://github.com/Andavin/Images>
- BKCommonLib: <https://github.com/bergerhealer/BKCommonLib>
- Xerial SQLite JDBC 3.50.3.0: <https://github.com/xerial/sqlite-jdbc/tree/3.50.3.0>
- SQLite copyright: <https://www.sqlite.org/copyright.html>
- Bukkit: <https://hub.spigotmc.org/stash/projects/SPIGOT/repos/bukkit/browse>
- Paper: <https://github.com/PaperMC/Paper>
- JetBrains Java Annotations 26.0.2: <https://github.com/JetBrains/java-annotations/tree/26.0.2>
- JUnit 5.12.2: <https://github.com/junit-team/junit5/tree/r5.12.2>
- Gradle 8.10.2: <https://github.com/gradle/gradle/tree/v8.10.2>

The distribution verification task checks the final JAR for the project license, this notice, the included Andavin/Images license, and the absence of server API, BKCommonLib, and SQLite JDBC classes.
