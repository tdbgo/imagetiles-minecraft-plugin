/*
 * Serialization compatibility code derived from Andavin/Images.
 * Copyright (c) 2020 Mark
 * SPDX-License-Identifier: MIT
 * See THIRD_PARTY_NOTICES.md and licenses/MIT-Andavin-Images.txt.
 */
package com.andavin.images.image;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import org.bukkit.block.BlockFace;

/** Serialization-compatible, behavior-free representation of an Images 2.5.x tile. */
public final class CustomImageSection implements Serializable {
    private static final long serialVersionUID = 572225588300845874L;

    private byte[] pixels;
    private BlockFace direction;
    private int rotation;
    private transient SerializedLocation location;

    private void readObject(ObjectInputStream input) throws IOException, ClassNotFoundException {
        input.defaultReadObject();
        location = SerializedLocation.read(input);
    }

    public byte[] getPixels() {
        return pixels == null ? null : pixels.clone();
    }

    public BlockFace getDirection() {
        return direction;
    }

    public int getRotation() {
        return rotation;
    }

    public SerializedLocation getLocation() {
        return location;
    }
}
