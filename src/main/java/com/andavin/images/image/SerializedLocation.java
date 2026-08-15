/*
 * Serialization compatibility code derived from Andavin/Images.
 * Copyright (c) 2020 Mark
 * SPDX-License-Identifier: MIT
 * See THIRD_PARTY_NOTICES.md and licenses/MIT-Andavin-Images.txt.
 */
package com.andavin.images.image;

import java.io.IOException;
import java.io.ObjectInputStream;

/** Value-only replacement for the Bukkit Location serialized by Images 2.5.x. */
public final class SerializedLocation {
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final float yaw;
    private final float pitch;

    private SerializedLocation(String worldName, int x, int y, int z, float yaw, float pitch) {
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    static SerializedLocation read(ObjectInputStream input) throws IOException, ClassNotFoundException {
        Object world = input.readObject();
        if (!(world instanceof String) || ((String) world).trim().isEmpty()) {
            throw new IOException("legacy location has no world name");
        }
        return new SerializedLocation(
                ((String) world).trim(),
                input.readInt(),
                input.readInt(),
                input.readInt(),
                input.readFloat(),
                input.readFloat()
        );
    }

    public String getWorldName() {
        return worldName;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public float getYaw() {
        return yaw;
    }

    public float getPitch() {
        return pitch;
    }
}
