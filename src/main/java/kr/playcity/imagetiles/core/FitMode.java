package kr.playcity.imagetiles.core;

import java.util.Locale;

public enum FitMode {
    CONTAIN,
    COVER,
    STRETCH;

    public static FitMode parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("fit mode is required");
        }
        return valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
