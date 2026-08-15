import java.io.DataInputStream
import java.util.zip.ZipFile
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile

plugins {
    java
}

group = "kr.playcity"
version = "0.3.0-SNAPSHOT"

repositories {
    mavenCentral()
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://ci.mg-dev.eu/plugin/repository/everything/")
}

val compatibilityLibraries by configurations.creating

data class CompatibilityTarget(val id: String, val api: String, val javaRelease: Int)

val compatibilityTargets = listOf(
    CompatibilityTarget("1_13_2", "org.spigotmc:spigot-api:1.13.2-R0.1-SNAPSHOT", 8),
    CompatibilityTarget("1_15_2", "org.spigotmc:spigot-api:1.15.2-R0.1-SNAPSHOT", 8),
    CompatibilityTarget("1_16_5", "org.spigotmc:spigot-api:1.16.5-R0.1-SNAPSHOT", 16),
    CompatibilityTarget("1_17_1", "io.papermc.paper:paper-api:1.17.1-R0.1-SNAPSHOT", 17),
    CompatibilityTarget("1_18_2", "io.papermc.paper:paper-api:1.18.2-R0.1-SNAPSHOT", 17),
    CompatibilityTarget("1_19_4", "io.papermc.paper:paper-api:1.19.4-R0.1-SNAPSHOT", 17),
    CompatibilityTarget("1_20_4", "io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT", 21),
    CompatibilityTarget("1_20_6", "io.papermc.paper:paper-api:1.20.6-R0.1-SNAPSHOT", 21),
    CompatibilityTarget("1_21_1", "io.papermc.paper:paper-api:1.21.1-R0.1-SNAPSHOT", 21),
    CompatibilityTarget("1_21_4", "io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT", 21),
    CompatibilityTarget("1_21_8", "io.papermc.paper:paper-api:1.21.8-R0.1-SNAPSHOT", 21),
    CompatibilityTarget("1_21_11", "io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT", 21),
    CompatibilityTarget("26_1_2", "io.papermc.paper:paper-api:26.1.2.build.74-stable", 25),
    CompatibilityTarget("26_2", "io.papermc.paper:paper-api:26.2.build.112-stable", 25)
)

dependencies {
    compileOnly("org.spigotmc:spigot-api:1.12.2-R0.1-SNAPSHOT")
    compileOnly("com.bergerkiller.bukkit:BKCommonLib:2.0.2")

    compatibilityLibraries("com.bergerkiller.bukkit:BKCommonLib:2.0.2")
    compatibilityLibraries("org.jetbrains:annotations:26.0.2")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.spigotmc:spigot-api:1.12.2-R0.1-SNAPSHOT")
    testRuntimeOnly("org.xerial:sqlite-jdbc:3.50.3.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(8)
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing", "-Xlint:-options"))
}

tasks.processResources {
    filteringCharset = "UTF-8"
    inputs.property("pluginVersion", project.version)
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
    from("LICENSE") {
        into("META-INF")
        rename { "LICENSE-ImageTiles.txt" }
    }
    from("THIRD_PARTY_NOTICES.md") {
        into("META-INF")
    }
    from("licenses") {
        into("META-INF/licenses/ImageTiles")
    }
}

val compatibilityCompileTasks = compatibilityTargets.map { target ->
    val targetConfiguration = configurations.create("compatibility${target.id}CompileOnly") {
        extendsFrom(compatibilityLibraries)
    }
    dependencies.add(targetConfiguration.name, target.api)

    tasks.register<JavaCompile>("compileCompatibility${target.id}Java") {
        description = "Compiles production sources against the Minecraft ${target.id.replace('_', '.')} API."
        group = "verification"
        source = sourceSets.main.get().java
        classpath = targetConfiguration
        destinationDirectory = layout.buildDirectory.dir("classes/java/compatibility/${target.id}")
        javaCompiler = javaToolchains.compilerFor {
            languageVersion = JavaLanguageVersion.of(25)
        }
        options.encoding = "UTF-8"
        // This compile gate uses the Java runtime required by the target API.
        // The production compile below remains Java 8 and is bytecode-verified.
        options.release.set(target.javaRelease)
        options.compilerArgs.addAll(listOf("-Xlint:-deprecation", "-Xlint:-removal"))
    }
}

val verifyJava8Bytecode by tasks.registering {
    description = "Verifies that every production class is Java 8 bytecode (major version 52)."
    group = "verification"
    dependsOn(tasks.classes)
    inputs.files(sourceSets.main.get().output.classesDirs)
    doLast {
        sourceSets.main.get().output.classesDirs.asFileTree
            .matching { include("**/*.class") }
            .forEach { classFile ->
                DataInputStream(classFile.inputStream().buffered()).use { input ->
                    val magic = input.readInt()
                    check(magic == 0xCAFEBABE.toInt()) { "Invalid class file: $classFile" }
                    input.readUnsignedShort()
                    val major = input.readUnsignedShort()
                    check(major <= 52) { "$classFile uses class version $major, expected <= 52" }
                }
            }
    }
}

val verifyVirtualOnlyMapStorage by tasks.registering {
    description = "Rejects production code paths that can materialize Bukkit maps or map items."
    group = "verification"
    inputs.files(sourceSets.main.get().java)
    doLast {
        val forbiddenTokens = linkedMapOf(
            "Bukkit.createMap" to "Bukkit map allocation",
            "MapView" to "Bukkit physical-map view",
            "MapRenderer" to "Bukkit physical-map renderer",
            "MapMeta" to "Bukkit physical-map item metadata",
            "createMapItem" to "physical map item creation",
            "materializeForGive" to "physical map materialization",
            "materialized-map-ids" to "legacy physical-map persistence",
            "StaticTileRenderer" to "physical map renderer implementation"
        )
        sourceSets.main.get().java.files.sortedBy { it.path }.forEach { sourceFile ->
            val source = sourceFile.readText(Charsets.UTF_8)
            forbiddenTokens.forEach { (token, purpose) ->
                check(!source.contains(token)) {
                    "$sourceFile contains forbidden $purpose token: $token"
                }
            }
        }
    }
}

val verifyDistributionMetadata by tasks.registering {
    description = "Verifies the plugin JAR contents and required license notices."
    group = "verification"
    dependsOn(tasks.jar)
    doLast {
        val archive = tasks.jar.get().archiveFile.get().asFile
        ZipFile(archive).use { zip ->
            check(zip.getEntry("kr/playcity/imagetiles/ImageTilesPlugin.class") != null) {
                "ImageTiles plugin entry point is missing from $archive"
            }
            check(zip.getEntry("com/andavin/images/image/CustomImage.class") != null) {
                "Legacy Images serialization compatibility classes are missing from $archive"
            }
            check(zip.entries().asSequence().none { entry ->
                entry.name.startsWith("org/bukkit/")
                    || entry.name.startsWith("io/papermc/")
                    || entry.name.startsWith("com/bergerkiller/")
                    || entry.name.startsWith("org/sqlite/")
            }) {
                "Server APIs, BKCommonLib, and SQLite JDBC must remain external dependencies"
            }
            listOf(
                "META-INF/LICENSE-ImageTiles.txt",
                "META-INF/THIRD_PARTY_NOTICES.md",
                "META-INF/licenses/ImageTiles/Apache-2.0.txt",
                "META-INF/licenses/ImageTiles/BSD-2-Clause-Zentus.txt",
                "META-INF/licenses/ImageTiles/MIT-Andavin-Images.txt",
                "META-INF/licenses/ImageTiles/NOTICE-sqlite-jdbc.txt"
            ).forEach { entry ->
                check(zip.getEntry(entry) != null) { "Missing distribution notice: $entry" }
            }
        }
    }
}

tasks.test {
    useJUnitPlatform()
    System.getProperty("imagetiles.legacyDb")?.let {
        systemProperty("imagetiles.legacyDb", it)
    }
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.check {
    dependsOn(compatibilityCompileTasks)
    dependsOn(verifyDistributionMetadata)
    dependsOn(verifyJava8Bytecode)
    dependsOn(verifyVirtualOnlyMapStorage)
}

tasks.jar {
    archiveBaseName.set("ImageTiles")
    manifest {
        attributes(
            "Implementation-Title" to rootProject.name,
            "Implementation-Version" to project.version
        )
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
