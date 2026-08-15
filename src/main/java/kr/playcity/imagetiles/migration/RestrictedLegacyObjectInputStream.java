package kr.playcity.imagetiles.migration;

import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Prevents a database BLOB from selecting arbitrary classes during deserialization. */
final class RestrictedLegacyObjectInputStream extends ObjectInputStream {
    private static final Set<String> ALLOWED = new HashSet<String>(Arrays.asList(
            "com.andavin.images.image.CustomImage",
            "com.andavin.images.image.CustomImageSection",
            "java.util.HashMap",
            "java.util.UUID",
            "java.lang.Integer",
            "java.lang.Number",
            "java.lang.Enum",
            "org.bukkit.block.BlockFace",
            "[B"
    ));

    RestrictedLegacyObjectInputStream(InputStream input) throws IOException {
        super(input);
    }

    @Override
    protected Class<?> resolveClass(ObjectStreamClass descriptor) throws IOException, ClassNotFoundException {
        if (!ALLOWED.contains(descriptor.getName())) {
            throw new InvalidClassException("legacy image contains a disallowed class", descriptor.getName());
        }
        return super.resolveClass(descriptor);
    }

    @Override
    protected Class<?> resolveProxyClass(String[] interfaces) throws IOException {
        throw new InvalidClassException("proxy classes are not allowed in legacy images");
    }
}
