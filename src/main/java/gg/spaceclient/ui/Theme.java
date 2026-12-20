package gg.spaceclient.ui;

import gg.spaceclient.SpaceClient;

/**
 * The interface's colours, in two palettes: a light one (white cards on a
 * cool sheet over a dimmed game, so it does not glare) and dark.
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
            BG_DEEP = 0xFF07080D;
            BG_MID = 0xFF15123A;
            PANEL = 0xF50A0B12;
            PANEL_ALT = 0xFF151724;
            BORDER = 0xFF272A3D;
            TEXT = 0xFFF5F6FC;
            TEXT_DIM = 0xFF9CA0B8;
            OFF = 0xFF4B4F68;
            LOCKED = 0xFFF87171;
            SIDEBAR = 0xFF05060B;
            SIDEBAR_PICK = 0x407C5CFF;
            CONTENT = 0xF50A0B12;
            CARD = 0xFF151726;
            CARD_HOVER = 0xFF20233A;
            CHIP = 0xFF1B1E30;
            CHIP_HOVER = 0xFF262A44;
            CHIP_BORDER = 0xFF363A52;
            CARD_FOOT = 0xFF11131F;
            BORDER_HOVER = 0xFF3A3E55;
            TEXT_ON_ACCENT = 0xFFFFFFFF;
            ROW = 0xFF151726;
            ROW_HOVER = 0xFF20233A;
            LABEL = 0xFFC3C6D6;
            LABEL_HOVER = 0xFFFFFFFF;
            TRACK = 0xFF2A2E45;
            KNOB_OFF = 0xFF8D91A6;
            ICON = 0xFF8E93AE;
            SCRIM = 0x99080910;
            VEIL = 0x80000000;
            WARN = 0xFFE8C46A;
            OK = 0xFF4ADE80;
            inkRgb = 0xFFFFFF;
        } else {
            // Porcelain: white cards on a cool, barely grey sheet, the world
            // behind dimmed rather than washed out, so nothing glares
            BG_DEEP = 0xFFE3E6EE;
            BG_MID = 0xFFD7DAF3;
            PANEL = 0xF7F2F3F8;
            PANEL_ALT = 0xFFE8EAF1;
            BORDER = 0xFFD5D9E3;
            TEXT = 0xFF0F1118;
            TEXT_DIM = 0xFF5A6076;
            OFF = 0xFFA3A8B9;
            LOCKED = 0xFFD92D2D;
            SIDEBAR = 0xFFE5E7EF;
            SIDEBAR_PICK = 0x264F46E5;
            CONTENT = 0xF7F2F3F8;
            CARD = 0xFFFFFFFF;
            CARD_HOVER = 0xFFF1EFFF;
            CHIP = 0xFFE7E9F0;
            CHIP_HOVER = 0xFFDCDFEA;
            CHIP_BORDER = 0xFFD2D6E1;
            CARD_FOOT = 0xFFF6F7FA;
            BORDER_HOVER = 0xFFBFC5D4;
            TEXT_ON_ACCENT = 0xFFFFFFFF;
            ROW = 0xFFFFFFFF;
            ROW_HOVER = 0xFFF1EFFF;
            LABEL = 0xFF1D2030;
            LABEL_HOVER = 0xFF05060B;
            TRACK = 0xFFD2D6E1;
            KNOB_OFF = 0xFFFFFFFF;
            ICON = 0xFF6A7087;
            SCRIM = 0x900D0F17;
            VEIL = 0x880D0F17;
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
        return dark ? 0xFF7C5CFF : 0xFF4F46E5;
    }

    /** The accent faded into the surface, for filled backgrounds behind text. */
    public static int accentDim() {
        return Ease.color(PANEL | 0xFF000000, accent(), dark ? 0.28f : 0.14f);
    }

    private Theme() {}
}
