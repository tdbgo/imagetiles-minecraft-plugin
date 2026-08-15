package kr.playcity.imagetiles.image;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;

public final class ProcessedImage {
    private final GridSize grid;
    private final FitMode fitMode;
    private final String sourceSha256;
    private final List<byte[]> tiles;

    public ProcessedImage(
            GridSize grid,
            FitMode fitMode,
            String sourceSha256,
            List<byte[]> tiles
    ) {
        this.grid = grid;
        this.fitMode = fitMode;
        this.sourceSha256 = sourceSha256;
        this.tiles = Collections.unmodifiableList(new ArrayList<byte[]>(tiles));
    }

    public GridSize getGrid() {
        return grid;
    }

    public FitMode getFitMode() {
        return fitMode;
    }

    public String getSourceSha256() {
        return sourceSha256;
    }

    public List<byte[]> getTiles() {
        return tiles;
    }
}
