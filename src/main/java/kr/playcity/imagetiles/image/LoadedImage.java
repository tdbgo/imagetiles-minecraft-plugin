package kr.playcity.imagetiles.image;

import java.awt.image.BufferedImage;

public final class LoadedImage {
    private final BufferedImage image;
    private final String sha256;

    public LoadedImage(BufferedImage image, String sha256) {
        this.image = image;
        this.sha256 = sha256;
    }

    public BufferedImage getImage() {
        return image;
    }

    public String getSha256() {
        return sha256;
    }
}
