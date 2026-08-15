package kr.playcity.imagetiles.model;

import java.util.Locale;

public enum ImageSourceType {
    LOCAL("local"),
    IMPORTED("imported"),
    LEGACY("legacy");

    private final String id;

    ImageSourceType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static ImageSourceType parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("source type is required");
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (ImageSourceType type : values()) {
            if (type.id.equals(normalized)) {
                return type;
            }
        }
        throw new IllegalArgumentException("unknown source type: " + value);
    }
}
