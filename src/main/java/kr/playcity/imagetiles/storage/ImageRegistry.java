package kr.playcity.imagetiles.storage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import kr.playcity.imagetiles.core.ImageNames;
import kr.playcity.imagetiles.model.ImageRecord;

public final class ImageRegistry {
    private Map<String, ImageRecord> records = Collections.emptyMap();

    public synchronized void replace(Map<String, ImageRecord> replacement) {
        TreeMap<String, ImageRecord> sorted = new TreeMap<String, ImageRecord>(replacement);
        records = Collections.unmodifiableMap(new LinkedHashMap<String, ImageRecord>(sorted));
    }

    public synchronized ImageRecord get(String name) {
        if (!ImageNames.isValid(name)) {
            return null;
        }
        return records.get(ImageNames.key(name));
    }

    public synchronized boolean contains(String name) {
        return get(name) != null;
    }

    public synchronized List<ImageRecord> list() {
        return Collections.unmodifiableList(new ArrayList<ImageRecord>(records.values()));
    }

    public synchronized Map<String, ImageRecord> snapshot() {
        return new LinkedHashMap<String, ImageRecord>(records);
    }

    public synchronized Map<String, ImageRecord> snapshotWith(ImageRecord record) {
        Map<String, ImageRecord> snapshot = snapshot();
        snapshot.put(record.getKey(), record);
        return snapshot;
    }

    public synchronized Map<String, ImageRecord> snapshotWithout(String name) {
        Map<String, ImageRecord> snapshot = snapshot();
        if (ImageNames.isValid(name)) {
            snapshot.remove(ImageNames.key(name));
        }
        return snapshot;
    }

    public synchronized Collection<String> keys() {
        return Collections.unmodifiableList(new ArrayList<String>(records.keySet()));
    }
}
