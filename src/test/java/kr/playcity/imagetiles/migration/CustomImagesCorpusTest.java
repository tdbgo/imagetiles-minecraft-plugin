package kr.playcity.imagetiles.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.EnumMap;
import java.util.Map;
import kr.playcity.imagetiles.model.DisplayFacing;
import kr.playcity.imagetiles.storage.TileCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomImagesCorpusTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void decodesAndValidatesCopiedProductionDatabaseWhenConfigured() throws Exception {
        String configured = System.getProperty("imagetiles.legacyDb");
        assumeTrue(configured != null && !configured.trim().isEmpty());
        Path database = Paths.get(configured);

        CustomImagesDatabaseReader.Result read = new CustomImagesDatabaseReader().read(database);
        CustomImagesMigrationPlanner.Plan plan = new CustomImagesMigrationPlanner().plan(read);

        assertEquals(83, read.getEntries().size());
        assertEquals(83, plan.getPlacements().size());
        assertTrue(plan.getTileCount() >= plan.getPlacements().size());
        Map<DisplayFacing, Integer> directions = new EnumMap<DisplayFacing, Integer>(DisplayFacing.class);
        for (CustomImagesMigrationPlanner.LegacyPlacement placement : plan.getPlacements()) {
            Integer count = directions.get(placement.getFacing());
            directions.put(placement.getFacing(), Integer.valueOf(count == null ? 1 : count.intValue() + 1));
        }
        assertTrue(directions.containsKey(DisplayFacing.UP) || directions.containsKey(DisplayFacing.DOWN));
        TileCache cache = new TileCache(temporaryDirectory.resolve("cache"));
        HashSet<String> cacheFiles = new HashSet<String>();
        for (CustomImagesMigrationPlanner.LegacyPlacement placement : plan.getPlacements()) {
            String cacheFile = cache.write(placement.getGrid(), placement.getTiles());
            cacheFiles.add(cacheFile);
            assertEquals(placement.getGrid(), cache.read(cacheFile, placement.getGrid()).getGrid());
        }
        long compressedBytes = 0L;
        for (String cacheFile : cacheFiles) {
            compressedBytes += Files.size(temporaryDirectory.resolve("cache").resolve(cacheFile));
        }
        assertTrue(compressedBytes < plan.getDatabaseBytes());
        try (java.util.stream.Stream<Path> files = Files.walk(temporaryDirectory)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().endsWith(".dat")));
        }
        System.out.println("CustomImages corpus: placements=" + plan.getPlacements().size()
                + ", tiles=" + plan.getTileCount() + ", directions=" + directions
                + ", cache-files=" + cacheFiles.size() + ", compressed-bytes=" + compressedBytes);
    }
}
