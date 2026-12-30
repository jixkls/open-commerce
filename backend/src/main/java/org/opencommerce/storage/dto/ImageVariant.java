package org.opencommerce.storage.dto;

/**
 * Generated JPEG size variants for every uploaded image.
 */
public enum ImageVariant {

    THUMB("thumb", 200),
    CARD("card", 600),
    ZOOM("zoom", 1600);

    private final String suffix;
    private final int maxSide;

    ImageVariant(String suffix, int maxSide) {
        this.suffix = suffix;
        this.maxSide = maxSide;
    }

    public String suffix() {
        return suffix;
    }

    public int maxSide() {
        return maxSide;
    }

    public String keySuffix() {
        return "_" + suffix + ".jpg";
    }

    public String keyFor(String baseKey) {
        return baseKey + keySuffix();
    }
}
