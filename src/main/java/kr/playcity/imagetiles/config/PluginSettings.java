package kr.playcity.imagetiles.config;

import kr.playcity.imagetiles.core.FitMode;
import org.bukkit.configuration.file.FileConfiguration;

public final class PluginSettings {
    private static final int HARD_MAX_TILES = 1024;
    private final String defaultLocale;
    private final String fallbackLocale;
    private final boolean usePlayerLocale;
    private final FitMode defaultFit;
    private final long maxFileBytes;
    private final long maxSourcePixels;
    private final int maxColumns;
    private final int maxRows;
    private final int maxTiles;
    private final int workerQueueSize;
    private final boolean urlImportsEnabled;
    private final boolean allowHttpImports;
    private final int maxRedirects;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final int totalTimeoutMillis;
    private final int maxUrlLength;
    private final int defaultPlacementDistance;
    private final int maxPlacementDistance;
    private final double showDistance;
    private final double hideDistance;
    private final int refreshIntervalTicks;
    private final int mapPacketsPerTick;

    private PluginSettings(
            String defaultLocale,
            String fallbackLocale,
            boolean usePlayerLocale,
            FitMode defaultFit,
            long maxFileBytes,
            long maxSourcePixels,
            int maxColumns,
            int maxRows,
            int maxTiles,
            int workerQueueSize,
            boolean urlImportsEnabled,
            boolean allowHttpImports,
            int maxRedirects,
            int connectTimeoutMillis,
            int readTimeoutMillis,
            int totalTimeoutMillis,
            int maxUrlLength,
            int defaultPlacementDistance,
            int maxPlacementDistance,
            double showDistance,
            double hideDistance,
            int refreshIntervalTicks,
            int mapPacketsPerTick
    ) {
        this.defaultLocale = defaultLocale;
        this.fallbackLocale = fallbackLocale;
        this.usePlayerLocale = usePlayerLocale;
        this.defaultFit = defaultFit;
        this.maxFileBytes = maxFileBytes;
        this.maxSourcePixels = maxSourcePixels;
        this.maxColumns = maxColumns;
        this.maxRows = maxRows;
        this.maxTiles = maxTiles;
        this.workerQueueSize = workerQueueSize;
        this.urlImportsEnabled = urlImportsEnabled;
        this.allowHttpImports = allowHttpImports;
        this.maxRedirects = maxRedirects;
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.readTimeoutMillis = readTimeoutMillis;
        this.totalTimeoutMillis = totalTimeoutMillis;
        this.maxUrlLength = maxUrlLength;
        this.defaultPlacementDistance = defaultPlacementDistance;
        this.maxPlacementDistance = maxPlacementDistance;
        this.showDistance = showDistance;
        this.hideDistance = hideDistance;
        this.refreshIntervalTicks = refreshIntervalTicks;
        this.mapPacketsPerTick = mapPacketsPerTick;
    }

    public static PluginSettings load(FileConfiguration config) {
        String defaultLocale = required(config.getString("language.default", "ko_KR"), "language.default");
        String fallbackLocale = required(config.getString("language.fallback", "en_US"), "language.fallback");
        boolean usePlayerLocale = config.getBoolean("language.use-player-locale", true);
        FitMode fit;
        try {
            fit = FitMode.parse(config.getString("generation.default-fit", "contain"));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("generation.default-fit must be contain, cover, or stretch");
        }

        long maxFileMib = positive(config.getLong("generation.max-file-size-mib", 64L), "generation.max-file-size-mib");
        long maxFileBytes = Math.multiplyExact(maxFileMib, 1024L * 1024L);
        long maxSourcePixels = positive(config.getLong("generation.max-source-pixels", 64_000_000L), "generation.max-source-pixels");
        int maxColumns = positiveInt(config.getInt("generation.max-columns", 32), "generation.max-columns");
        int maxRows = positiveInt(config.getInt("generation.max-rows", 32), "generation.max-rows");
        int maxTiles = positiveInt(config.getInt("generation.max-tiles", 256), "generation.max-tiles");
        int workerQueueSize = positiveInt(config.getInt("generation.worker-queue-size", 4), "generation.worker-queue-size");
        if (maxColumns > HARD_MAX_TILES || maxRows > HARD_MAX_TILES || maxTiles > HARD_MAX_TILES) {
            throw new IllegalArgumentException("generation grid limits may not exceed " + HARD_MAX_TILES);
        }

        boolean urlImportsEnabled = config.getBoolean("imports.enabled", true);
        boolean allowHttpImports = config.getBoolean("imports.allow-http", false);
        int maxRedirects = nonNegativeInt(config.getInt("imports.max-redirects", 3), "imports.max-redirects");
        int connectTimeoutMillis = positiveInt(
                config.getInt("imports.connect-timeout-ms", 5_000),
                "imports.connect-timeout-ms"
        );
        int readTimeoutMillis = positiveInt(
                config.getInt("imports.read-timeout-ms", 15_000),
                "imports.read-timeout-ms"
        );
        int totalTimeoutMillis = positiveInt(
                config.getInt("imports.total-timeout-ms", 30_000),
                "imports.total-timeout-ms"
        );
        int maxUrlLength = positiveInt(config.getInt("imports.max-url-length", 2_048), "imports.max-url-length");
        if (maxUrlLength < 64) {
            throw new IllegalArgumentException("imports.max-url-length must be at least 64");
        }

        int defaultPlacementDistance = positiveInt(
                config.getInt("display.default-placement-distance", 4),
                "display.default-placement-distance"
        );
        int maxPlacementDistance = positiveInt(
                config.getInt("display.max-placement-distance", 32),
                "display.max-placement-distance"
        );
        if (defaultPlacementDistance > maxPlacementDistance) {
            throw new IllegalArgumentException("display.default-placement-distance must not exceed display.max-placement-distance");
        }
        double showDistance = positiveDouble(
                config.getDouble("display.show-distance", 64.0D),
                "display.show-distance"
        );
        double hideDistance = positiveDouble(
                config.getDouble("display.hide-distance", 80.0D),
                "display.hide-distance"
        );
        if (hideDistance < showDistance) {
            throw new IllegalArgumentException("display.hide-distance must be at least display.show-distance");
        }
        int refreshIntervalTicks = positiveInt(
                config.getInt("display.refresh-interval-ticks", 10),
                "display.refresh-interval-ticks"
        );
        int mapPacketsPerTick = positiveOrUnlimited(
                config.getInt("display.map-packets-per-tick", 64),
                "display.map-packets-per-tick"
        );

        if ((long) maxColumns * maxRows < maxTiles) {
            maxTiles = Math.multiplyExact(maxColumns, maxRows);
        }
        return new PluginSettings(
                defaultLocale,
                fallbackLocale,
                usePlayerLocale,
                fit,
                maxFileBytes,
                maxSourcePixels,
                maxColumns,
                maxRows,
                maxTiles,
                workerQueueSize,
                urlImportsEnabled,
                allowHttpImports,
                maxRedirects,
                connectTimeoutMillis,
                readTimeoutMillis,
                totalTimeoutMillis,
                maxUrlLength,
                defaultPlacementDistance,
                maxPlacementDistance,
                showDistance,
                hideDistance,
                refreshIntervalTicks,
                mapPacketsPerTick
        );
    }

    private static String required(String value, String path) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(path + " must not be blank");
        }
        return value.trim();
    }

    private static long positive(long value, String path) {
        if (value < 1L) {
            throw new IllegalArgumentException(path + " must be positive");
        }
        return value;
    }

    private static int positiveInt(int value, String path) {
        if (value < 1) {
            throw new IllegalArgumentException(path + " must be positive");
        }
        return value;
    }

    private static int nonNegativeInt(int value, String path) {
        if (value < 0) {
            throw new IllegalArgumentException(path + " must not be negative");
        }
        return value;
    }

    private static int positiveOrUnlimited(int value, String path) {
        if (value != -1 && value < 1) {
            throw new IllegalArgumentException(path + " must be -1 or positive");
        }
        return value;
    }

    private static double positiveDouble(double value, String path) {
        if (!Double.isFinite(value) || value <= 0.0D) {
            throw new IllegalArgumentException(path + " must be a finite positive number");
        }
        return value;
    }

    public String getDefaultLocale() {
        return defaultLocale;
    }

    public String getFallbackLocale() {
        return fallbackLocale;
    }

    public boolean isUsePlayerLocale() {
        return usePlayerLocale;
    }

    public FitMode getDefaultFit() {
        return defaultFit;
    }

    public long getMaxFileBytes() {
        return maxFileBytes;
    }

    public long getMaxSourcePixels() {
        return maxSourcePixels;
    }

    public int getMaxColumns() {
        return maxColumns;
    }

    public int getMaxRows() {
        return maxRows;
    }

    public int getMaxTiles() {
        return maxTiles;
    }

    public int getWorkerQueueSize() {
        return workerQueueSize;
    }

    public boolean isUrlImportsEnabled() {
        return urlImportsEnabled;
    }

    public boolean isAllowHttpImports() {
        return allowHttpImports;
    }

    public int getMaxRedirects() {
        return maxRedirects;
    }

    public int getConnectTimeoutMillis() {
        return connectTimeoutMillis;
    }

    public int getReadTimeoutMillis() {
        return readTimeoutMillis;
    }

    public int getTotalTimeoutMillis() {
        return totalTimeoutMillis;
    }

    public int getMaxUrlLength() {
        return maxUrlLength;
    }

    public int getDefaultPlacementDistance() {
        return defaultPlacementDistance;
    }

    public int getMaxPlacementDistance() {
        return maxPlacementDistance;
    }

    public double getShowDistance() {
        return showDistance;
    }

    public double getHideDistance() {
        return hideDistance;
    }

    public int getRefreshIntervalTicks() {
        return refreshIntervalTicks;
    }

    public int getMapPacketsPerTick() {
        return mapPacketsPerTick;
    }
}
