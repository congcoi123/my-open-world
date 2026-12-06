package com.tenio.myworld.shared;

/** Geometry and display metadata for the shared nine-zone map. */
public final class WorldLayout {

    /** Length of a zone edge in world units. */
    public static final int SIZE = 512;
    /** Number of rows and columns. */
    public static final int GRID = 3;
    /** Full width and height in world units. */
    public static final int EXTENT = GRID * SIZE;
    /** Number of deployed zones. */
    public static final int COUNT = GRID * GRID;
    /** Half-width of a handoff corridor. */
    public static final int HANDOFF = 32;
    /** Main spawn coordinate on both axes. */
    public static final int SPAWN = EXTENT / 2;

    private static final String[] NAMES = {"Mossfen", "Amberreach", "Emberfall",
        "Moonmere", "Elderheart", "Sunspire", "Frostgrove", "Starhollow", "Violetmoor"};
    private static final int[] COLORS = {0x40775c, 0x8e7942, 0x8f4e3e,
        0x466b91, 0x627d41, 0x9a6547, 0x4f8286, 0x625e84, 0x795277};

    private WorldLayout() {
    }

    /**
     * Finds the owning zone for a clamped position.
     * @param x horizontal world coordinate
     * @param y vertical world coordinate
     * @return zero-based zone index
     */
    public static int zone(float x, float y) {
        return (int) clamp(y) / SIZE * GRID + (int) clamp(x) / SIZE;
    }

    /**
     * Keeps a coordinate in the map.
     * @param value world coordinate
     * @return clamped coordinate
     */
    public static float clamp(float value) {
        return Math.max(0, Math.min(EXTENT - 1, value));
    }

    /**
     * Returns the fantasy name displayed for a zone.
     * @param index zero-based zone index
     * @return zone name
     */
    public static String name(int index) {
        return NAMES[index];
    }

    /**
     * Returns the zone's RGB display color.
     * @param index zero-based zone index
     * @return packed RGB color
     */
    public static int color(int index) {
        return COLORS[index];
    }

    /**
     * Returns the durable identifier shared by storage and Compose.
     * @param index zero-based zone index
     * @return zone service identifier
     */
    public static String service(int index) {
        return "zone-" + (index + 1);
    }
}
