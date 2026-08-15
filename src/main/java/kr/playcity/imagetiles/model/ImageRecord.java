package kr.playcity.imagetiles.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.core.ImageNames;

public final class ImageRecord {
    private final String key;
    private final String name;
    private final String source;
    private final ImageSourceType sourceType;
    private final String sourceFile;
    private final GridSize grid;
    private final FitMode fitMode;
    private final List<Integer> mapIds;
    private final boolean virtualMapIds;
    private final String cacheFile;
    private final String sourceSha256;
    private final String paletteKey;
    private final String createdBy;
    private final long createdAt;

    public ImageRecord(
            String name,
            String source,
            GridSize grid,
            FitMode fitMode,
            List<Integer> mapIds,
            boolean virtualMapIds,
            String cacheFile,
            String sourceSha256,
            String paletteKey,
            String createdBy,
            long createdAt
    ) {
        this(
                name,
                source,
                ImageSourceType.LOCAL,
                source,
                grid,
                fitMode,
                mapIds,
                virtualMapIds,
                cacheFile,
                sourceSha256,
                paletteKey,
                createdBy,
                createdAt
        );
    }

    public ImageRecord(
            String name,
            String source,
            ImageSourceType sourceType,
            String sourceFile,
            GridSize grid,
            FitMode fitMode,
            List<Integer> mapIds,
            boolean virtualMapIds,
            String cacheFile,
            String sourceSha256,
            String paletteKey,
            String createdBy,
            long createdAt
    ) {
        this.key = ImageNames.key(name);
        this.name = name;
        this.source = required(source, "source");
        if (sourceType == null) {
            throw new IllegalArgumentException("source type is required");
        }
        this.sourceType = sourceType;
        this.sourceFile = required(sourceFile, "source file");
        this.grid = grid;
        this.fitMode = fitMode;
        if (mapIds == null || mapIds.size() != grid.getTileCount()) {
            throw new IllegalArgumentException("map ID count does not match the image grid");
        }
        validateMapIds(mapIds, "map IDs");
        this.mapIds = Collections.unmodifiableList(new ArrayList<Integer>(mapIds));
        this.virtualMapIds = virtualMapIds;
        this.cacheFile = cacheFile;
        this.sourceSha256 = sourceSha256;
        this.paletteKey = paletteKey;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public String getSource() {
        return source;
    }

    public ImageSourceType getSourceType() {
        return sourceType;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public GridSize getGrid() {
        return grid;
    }

    public FitMode getFitMode() {
        return fitMode;
    }

    public List<Integer> getMapIds() {
        return mapIds;
    }

    public boolean usesVirtualMapIds() {
        return virtualMapIds;
    }

    public String getCacheFile() {
        return cacheFile;
    }

    public String getSourceSha256() {
        return sourceSha256;
    }

    public String getPaletteKey() {
        return paletteKey;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    private static Set<Integer> validateMapIds(List<Integer> mapIds, String label) {
        Set<Integer> unique = new HashSet<Integer>();
        for (Integer mapId : mapIds) {
            if (mapId == null || mapId.intValue() < 0 || !unique.add(mapId)) {
                throw new IllegalArgumentException(label + " must be unique non-negative integers");
            }
        }
        return unique;
    }

    private static String required(String value, String label) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " is required");
        }
        return value.trim();
    }
}
