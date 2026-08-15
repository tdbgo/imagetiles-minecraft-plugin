package kr.playcity.imagetiles.storage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import kr.playcity.imagetiles.model.PlacementRecord;

/** Immutable-snapshot registry with a coarse, per-world 16-block spatial index. */
public final class PlacementRegistry {
    private static final int BUCKET_SIZE = 16;

    private Map<UUID, PlacementRecord> records = Collections.emptyMap();
    private Map<UUID, Map<Long, List<PlacementRecord>>> spatial = Collections.emptyMap();

    public synchronized void replace(Map<UUID, PlacementRecord> replacement) {
        List<PlacementRecord> ordered = new ArrayList<PlacementRecord>(replacement.values());
        Collections.sort(ordered, new Comparator<PlacementRecord>() {
            @Override
            public int compare(PlacementRecord left, PlacementRecord right) {
                int world = left.getWorldName().compareToIgnoreCase(right.getWorldName());
                if (world != 0) {
                    return world;
                }
                return left.getId().compareTo(right.getId());
            }
        });

        Map<UUID, PlacementRecord> orderedRecords = new LinkedHashMap<UUID, PlacementRecord>();
        Map<UUID, Map<Long, List<PlacementRecord>>> mutableSpatial =
                new HashMap<UUID, Map<Long, List<PlacementRecord>>>();
        for (PlacementRecord record : ordered) {
            orderedRecords.put(record.getId(), record);
            Map<Long, List<PlacementRecord>> world = mutableSpatial.get(record.getWorldId());
            if (world == null) {
                world = new HashMap<Long, List<PlacementRecord>>();
                mutableSpatial.put(record.getWorldId(), world);
            }
            long key = bucketKey(floorBucket(record.getAnchorX()), floorBucket(record.getAnchorZ()));
            List<PlacementRecord> bucket = world.get(Long.valueOf(key));
            if (bucket == null) {
                bucket = new ArrayList<PlacementRecord>();
                world.put(Long.valueOf(key), bucket);
            }
            bucket.add(record);
        }

        Map<UUID, Map<Long, List<PlacementRecord>>> frozenSpatial =
                new HashMap<UUID, Map<Long, List<PlacementRecord>>>();
        for (Map.Entry<UUID, Map<Long, List<PlacementRecord>>> worldEntry : mutableSpatial.entrySet()) {
            Map<Long, List<PlacementRecord>> world = new HashMap<Long, List<PlacementRecord>>();
            for (Map.Entry<Long, List<PlacementRecord>> bucketEntry : worldEntry.getValue().entrySet()) {
                world.put(bucketEntry.getKey(), Collections.unmodifiableList(bucketEntry.getValue()));
            }
            frozenSpatial.put(worldEntry.getKey(), Collections.unmodifiableMap(world));
        }
        records = Collections.unmodifiableMap(orderedRecords);
        spatial = Collections.unmodifiableMap(frozenSpatial);
    }

    public synchronized PlacementRecord get(UUID id) {
        return records.get(id);
    }

    /** Resolves either a full UUID or an unambiguous UUID prefix of at least four characters. */
    public synchronized PlacementRecord find(String value) {
        if (value == null) {
            return null;
        }
        String prefix = value.trim().toLowerCase(Locale.ROOT);
        if (prefix.length() < 4) {
            return null;
        }
        PlacementRecord match = null;
        for (PlacementRecord record : records.values()) {
            if (record.getId().toString().startsWith(prefix)) {
                if (match != null) {
                    return null;
                }
                match = record;
            }
        }
        return match;
    }

    public synchronized boolean hasImage(String imageKey) {
        for (PlacementRecord record : records.values()) {
            if (record.getImageKey().equals(imageKey)) {
                return true;
            }
        }
        return false;
    }

    public synchronized List<PlacementRecord> list() {
        return Collections.unmodifiableList(new ArrayList<PlacementRecord>(records.values()));
    }

    public synchronized Map<UUID, PlacementRecord> snapshot() {
        return new LinkedHashMap<UUID, PlacementRecord>(records);
    }

    public synchronized Collection<String> shortIds() {
        List<String> ids = new ArrayList<String>(records.size());
        for (PlacementRecord record : records.values()) {
            ids.add(record.getShortId());
        }
        return Collections.unmodifiableList(ids);
    }

    /**
     * Returns spatial bucket candidates. Exact 3D distance is deliberately
     * checked by the display manager after image dimensions are known.
     */
    public synchronized List<PlacementRecord> nearby(UUID worldId, double x, double z, double radius) {
        Map<Long, List<PlacementRecord>> world = spatial.get(worldId);
        if (world == null) {
            return Collections.emptyList();
        }
        int minX = floorBucket(x - radius);
        int maxX = floorBucket(x + radius);
        int minZ = floorBucket(z - radius);
        int maxZ = floorBucket(z + radius);
        List<PlacementRecord> result = new ArrayList<PlacementRecord>();
        for (int bucketX = minX; bucketX <= maxX; bucketX++) {
            for (int bucketZ = minZ; bucketZ <= maxZ; bucketZ++) {
                List<PlacementRecord> bucket = world.get(Long.valueOf(bucketKey(bucketX, bucketZ)));
                if (bucket != null) {
                    result.addAll(bucket);
                }
            }
        }
        return result;
    }

    private static int floorBucket(double coordinate) {
        return (int) Math.floor(coordinate / BUCKET_SIZE);
    }

    private static long bucketKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
