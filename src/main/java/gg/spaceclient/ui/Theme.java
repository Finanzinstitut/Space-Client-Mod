package gg.spaceclient.ui;

import gg.spaceclient.SpaceClient;

/**
 * The interface's colours, in two palettes: light (the default, matching the
 * launcher) and dark.
 *
 * The fields are not final on purpose. Every screen reads them while it draws,
 * so switching the palette is one call to {@link #apply} and the next frame is
 * in the other colours - no screen needs to know there are two. Every value is
 * ARGB; a plain RGB value renders fully transparent in this version.
 */
public final class Theme {
    // --- surfaces ---
    public static int BG_DEEP;
    public static int BG_MID;
    public static int PANEL;
    public static int PANEL_ALT;
    public static int BORDER;
    public static int TEXT;
    public static int TEXT_DIM;

    /** The "on" colour: the accent in both palettes. */
    public static int CYAN;
    public static int OFF;

    /** A feature this account lacks the rank for: the name struck through in red. */
    public static int LOCKED;

    // --- card layout ---
    public static int SIDEBAR;
    public static int SIDEBAR_PICK;
    public static int CONTENT;
    public static int CARD;
    public static int CARD_HOVER;
    public static int CHIP;
    public static int CHIP_HOVER;
    public static int CHIP_BORDER;
    public static int CARD_FOOT;
    public static int BORDER_HOVER;

    /** Text on a filled accent shape. */
    public static int TEXT_ON_ACCENT;

    // --- rows (toggles, sliders, choices, keys) ---
    public static int ROW;
    public static int ROW_HOVER;
    /** A row's label, idle and under the pointer. */
    public static int LABEL;
    public static int LABEL_HOVER;
    /** The track of a switch or slider that is off, and key chips. */
    public static int TRACK;
    /** The knob of a switch that is off. */
    public static int KNOB_OFF;
    /** Small icons and arrows at rest. */
    public static int ICON;
    /** Something to watch out for: amber, darker on the light palette. */
    public static int WARN;
    /** Fine, working, connected. */
    public static int OK;
    /** Over the main menu wallpaper, behind a screen. */
    public static int VEIL;
    /** Over the game world, behind a screen. */
    public static int SCRIM;

    private static boolean dark;
    private static int inkRgb;

    static { apply(false); }

    /** Switches every colour above to the light or the dark palette. */
    public static void apply(boolean useDark) {
        dark = useDark;
        if (useDark) {
            BG_DEEP = 0xFF0B0C13;
            BG_MID = 0xFF181633;
            PANEL = 0xF5141621;
            PANEL_ALT = 0xFF1B1D2A;
            BORDER = 0xFF282B3B;
            TEXT = 0xFFEEF0F8;
            TEXT_DIM = 0xFF8D91A6;
            OFF = 0xFF4A4E63;
            LOCKED = 0xFFF87171;
            SIDEBAR = 0xFF10121B;
            SIDEBAR_PICK = 0x337C74FF;
            CONTENT = 0xF5141621;
            CARD = 0xFF1C1E2B;
            CARD_HOVER = 0xFF252838;
            CHIP = 0xFF23263A;
            CHIP_HOVER = 0xFF2D3048;
            CHIP_BORDER = 0xFF363A52;
            CARD_FOOT = 0xFF171926;
            BORDER_HOVER = 0xFF3A3E55;
            TEXT_ON_ACCENT = 0xFFFFFFFF;
            ROW = 0xFF1C1E2B;
            ROW_HOVER = 0xFF252838;
            LABEL = 0xFFC3C6D6;
            LABEL_HOVER = 0xFFFFFFFF;
            TRACK = 0xFF2E3142;
            KNOB_OFF = 0xFF8D91A6;
            ICON = 0xFF8D91A6;
            SCRIM = 0x99080910;
            VEIL = 0x80000000;
            WARN = 0xFFE8C46A;
            OK = 0xFF4ADE80;
            inkRgb = 0xFFFFFF;
        } else {
            BG_DEEP = 0xFFF3F4F8;
            BG_MID = 0xFFE9EBFF;
            PANEL = 0xF8FFFFFF;
            PANEL_ALT = 0xFFF7F8FB;
            BORDER = 0xFFE5E7EF;
            TEXT = 0xFF12131A;
            TEXT_DIM = 0xFF6C7083;
            OFF = 0xFFB4B8C8;
            LOCKED = 0xFFDC2626;
            SIDEBAR = 0xFFF5F6FA;
            SIDEBAR_PICK = 0x224F46E5;
            CONTENT = 0xF8FFFFFF;
            CARD = 0xFFF5F6FA;
            CARD_HOVER = 0xFFECEEFF;
            CHIP = 0xFFECEEF5;
            CHIP_HOVER = 0xFFE1E4F2;
            CHIP_BORDER = 0xFFD6D9E4;
            CARD_FOOT = 0xFFEFF1F6;
            BORDER_HOVER = 0xFFD0D4E2;
            TEXT_ON_ACCENT = 0xFFFFFFFF;
            ROW = 0xFFF5F6FA;
            ROW_HOVER = 0xFFECEEFF;
            LABEL = 0xFF3C4050;
            LABEL_HOVER = 0xFF12131A;
            TRACK = 0xFFDADDE7;
            KNOB_OFF = 0xFFFFFFFF;
            ICON = 0xFF8D91A6;
            SCRIM = 0x8CEEF0F6;
            VEIL = 0xD9F1F2F7;
            WARN = 0xFFB45309;
            OK = 0xFF16A34A;
            inkRgb = 0x12131A;
        }
        CYAN = accent();
    }

    /** Follows the saved setting; cheap enough to call every frame. */
    public static void sync() {
        if (SpaceClient.getSettings() == null) return;
        boolean wanted = "DARK".equals(SpaceClient.getSettings().uiTheme());
        if (wanted != dark) apply(wanted);
        CYAN = accent();
    }

    public static boolean dark() { return dark; }

    /**
     * The colour of lines and washes at a given strength: white on the dark
     * palette, ink on the light one. What a "0x12FFFFFF" divider was on black.
     */
    public static int ink(int alpha) {
        return ((alpha & 0xFF) << 24) | inkRgb;
    }

    public static int backdrop() {
        if (SpaceClient.getSettings() == null) return BG_DEEP;
        return switch (SpaceClient.getSettings().backgroundStyle()) {
            case "SOLID_BLACK" -> dark ? 0xFF000000 : 0xFFFFFFFF;
            case "TRANSPARENT" -> dark ? 0x66000000 : 0x66FFFFFF;
            case "DARK" -> dark ? 0xF0070708 : BG_DEEP;
            default -> BG_DEEP;
        };
    }

    /** The drawn gradient background, the default. */
    public static boolean spaceBackdrop() {
        return SpaceClient.getSettings().backgroundStyle().equals("SPACE");
    }

    /** The accent: the one picked on the wheel, or the palette's indigo if none was. */
    public static int accent() {
        int picked = SpaceClient.getSettings() == null ? 0 : SpaceClient.getSettings().pickedAccent();
        if (picked != 0) return picked;
        return dark ? 0xFF7C74FF : 0xFF4F46E5;
    }

    /** The accent faded into the surface, for filled backgrounds behind text. */
    public static int accentDim() {
        return Ease.color(PANEL | 0xFF000000, accent(), dark ? 0.28f : 0.14f);
    }

    private Theme() {}
}
