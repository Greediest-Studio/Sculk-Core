package sculk.core.compatheight;

/** Bootstrap-safe configuration bridge: no game classes are loaded from this class. */
public final class SculkHeightSettings {
    public static volatile boolean LEGACY_HEIGHT_MODE;
    private SculkHeightSettings() { }
}
