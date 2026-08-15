package kr.playcity.imagetiles.core;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ImageNames {
    private static final Pattern VALID = Pattern.compile("[\\p{L}\\p{N}._-]{1,64}");

    private ImageNames() {
    }

    public static boolean isValid(String name) {
        return name != null && VALID.matcher(name).matches();
    }

    public static String key(String name) {
        if (!isValid(name)) {
            throw new IllegalArgumentException("invalid image name");
        }
        return name.toLowerCase(Locale.ROOT);
    }
}
