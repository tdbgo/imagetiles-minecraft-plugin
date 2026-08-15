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
import java.util.Map;
import java.util.UUID;
import org.bukkit.block.BlockFace;

/** Serialization-compatible, behavior-free representation of Images 2.5.x data. */
public final class CustomImage implements Serializable {
    private static final long serialVersionUID = 152608317193555652L;

    private UUID creator;
    private String imageName;
    private BlockFace direction;
    @SuppressWarnings("serial")
    private Map<Integer, CustomImageSection> sections;
    private transient SerializedLocation location;

    private void readObject(ObjectInputStream input) throws IOException, ClassNotFoundException {
        input.defaultReadObject();
        location = SerializedLocation.read(input);
    }

    public UUID getCreator() {
        return creator;
    }

    public String getImageName() {
        return imageName;
    }

    public BlockFace getDirection() {
        return direction;
    }

    public Map<Integer, CustomImageSection> getSections() {
        return sections;
    }

    public SerializedLocation getLocation() {
        return location;
    }
}
