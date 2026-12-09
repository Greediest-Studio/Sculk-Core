package sculk.core.world;

import net.minecraft.world.World;
import sculk.core.compatheight.SculkHeightSettings;

/** Converts the unchanged source terrain coordinates into the selected dimension height. */
public final class SculkHeight {
    public static final int SOURCE_MIN_Y = -64;
    public static final int SOURCE_MAX_Y_EXCLUSIVE = 320;
    public static final int LEGACY_Y_OFFSET = 64;
    /** Biome-layer boundary and vanilla reference height, never an ocean fill level. */
    public static final int SOURCE_SEA_LEVEL = 65;
    /** Underground palettes stop at legacy Y=110 (modern/source Y=46). */
    public static final int SOURCE_CAVE_SURFACE_MAX_Y = 110 - LEGACY_Y_OFFSET;
    private SculkHeight() { }

    public static boolean legacyMode() { return SculkHeightSettings.LEGACY_HEIGHT_MODE; }
    public static int yOffset() { return legacyMode() ? LEGACY_Y_OFFSET : 0; }
    public static int minY() { return legacyMode() ? 0 : SOURCE_MIN_Y; }
    public static int maxYExclusive() { return legacyMode() ? 256 : SOURCE_MAX_Y_EXCLUSIVE; }
    public static int toWorldY(int sourceY) { return sourceY + yOffset(); }
    public static int toSourceY(int worldY) { return worldY - yOffset(); }
    public static int seaLevel() { return toWorldY(SOURCE_SEA_LEVEL); }
    public static boolean caveSurfaceAllowed(int sourceY) { return sourceY <= SOURCE_CAVE_SURFACE_MAX_Y; }
    public static int caveTitleBoundary() { return seaLevel() - 15; }
    /** Explicit roof heights for worlds supplied exclusively by underground addons. */
    public static int undergroundRoofY() { return legacyMode() ? 128 : 65; }
    public static int undergroundRoofSourceY() { return toSourceY(undergroundRoofY()); }
    public static int offset(World world) {
        return world != null && world.provider instanceof SculkWorldProvider ? yOffset() : 0;
    }
    public static boolean containsSourceY(int sourceY) {
        int y = toWorldY(sourceY);
        return y >= minY() && y < maxYExclusive();
    }
}
