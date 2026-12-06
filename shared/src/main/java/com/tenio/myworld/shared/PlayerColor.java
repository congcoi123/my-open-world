package com.tenio.myworld.shared;

import java.util.UUID;

/** Derives a bright, stable player color independently of the observer and zone. */
public final class PlayerColor {

    private static final int LOW = 88;
    private static final int HIGH = 255;
    private static final int CHANNEL_BITS = 8;
    private static final int CHANNEL_MASK = 255;

    private PlayerColor() {
    }

    /**
     * Returns the same packed RGB color whenever the player identity is used.
     *
     * @param identity the player's durable guest identity
     * @return bright packed RGB color for sprites and map markers
     */
    public static int fromIdentity(UUID identity) {
        long colorBits = identity.getMostSignificantBits() ^ identity.getLeastSignificantBits();
        int hue = (int) Long.remainderUnsigned(colorBits, 6);
        int middle = LOW + (int) ((colorBits >>> 8) & CHANNEL_MASK) * (HIGH - LOW) / CHANNEL_MASK;
        int minimum = LOW + (int) ((colorBits >>> 24) & CHANNEL_MASK) / 2;
        middle = Math.max(minimum, middle);
        return switch (hue) {
            case 0 -> rgb(HIGH, middle, minimum);
            case 1 -> rgb(middle, HIGH, minimum);
            case 2 -> rgb(minimum, HIGH, middle);
            case 3 -> rgb(minimum, middle, HIGH);
            case 4 -> rgb(middle, minimum, HIGH);
            default -> rgb(HIGH, minimum, middle);
        };
    }

    private static int rgb(int red, int green, int blue) {
        return (red << (2 * CHANNEL_BITS)) | (green << CHANNEL_BITS) | blue;
    }
}
