package gg.spaceclient.config;

import com.google.gson.JsonObject;
import gg.spaceclient.setting.ColorSetting;

import java.util.Arrays;
import java.util.List;

/**
 * Interface-wide settings, kept separate from the per-module ones because they
 * apply to the menu itself rather than to anything in the world.
 */
public class ClientSettings {
    /**
     * The photographs come after the drawn styles on purpose.
     *
     * Cycling starts at the cheap ones, so somebody who just wants a plain
     * background never has to page through three images to reach it.
     */
    public static final List<String> BACKGROUND_STYLES =
            Arrays.asList("SPACE", "DARK", "SOLID_BLACK", "TRANSPARENT",
                    "AURORA", "NEBULA", "BLACK_HOLE", "GALAXY");

    private String backgroundStyle = "SPACE";

    /**
     * Which font the game draws with.
     *
     * DEFAULT is Minecraft's own, and it is the default on purpose: up to 1.8.2
     * this client replaced the font for everybody with no setting to turn it
     * off, which is not a decision a HUD mod should be making on its own. The
     * old Open Sans override is still available, but now as a choice.
     *
     * This is only what the menu displays. The game reads its font from the
     * selected resource packs, which Minecraft stores itself - see FontPacks.
     */
    private String fontStyle = gg.spaceclient.font.FontStyle.INTER;
    /** Whether this config has been moved onto Inter once, the day it became the default. */
    private boolean interOffered = true;

    /**
     * The accent lives in a ColorSetting so the same colour wheel widget the
     * modules use can drive it too.
     */
    /**
     * Whether the client replaces the game's title screen.
     *
     * On by default because it is the most visible thing the client does, but
     * a setting rather than a fact: the custom menu plays a short animation on
     * every launch, and somebody restarting repeatedly to test a mod wants
     * that gone. Turning it off restores vanilla's screen completely.
     */
    private boolean customMenu = true;

    /**
     * How large the right shift menu is drawn, in percent.
     *
     * The menu is sized for the GUI scale, and at the larger GUI scales that
     * means it covers nearly the whole game - which is exactly where you want
     * to watch a HUD element change as you switch it. Scaling the menu alone
     * leaves everything else at the size the player chose.
     */
    public static final int[] MENU_SCALES = {100, 85, 60, 70};

    private int menuScale = 100;

    public int menuScale() { return menuScale; }

    /** Steps to the next smaller size, and from the smallest back to full. */
    public void cycleMenuScale() {
        for (int i = 0; i < MENU_SCALES.length; i++) {
            if (MENU_SCALES[i] == menuScale) {
                menuScale = MENU_SCALES[(i + 1) % MENU_SCALES.length];
                return;
            }
        }
        menuScale = 100;
    }

    public boolean customMenu() { return customMenu; }

    public void setCustomMenu(boolean value) { this.customMenu = value; }

    private final ColorSetting accent = new ColorSetting(
            "accent", "Accent colour", "Colour used across the interface", NEUTRAL_ACCENT);

    /** The violet this shipped with, kept so a config that still carries it
     *  can be recognised as never having been changed. */
    private static final int LEGACY_ACCENT = 0xFF7C5CFF;

    /** Near white. In a black interface the accent marks what is on, and a
     *  hue on every active row is what made the old menu look tinted. */
    private static final int NEUTRAL_ACCENT = 0xFFE9E9EF;
    // The launcher's violet, so the in-game menu matches it out of the box.
    public String backgroundStyle() { return backgroundStyle; }
    public String fontStyle() { return fontStyle; }

    public void setFontStyle(String id) {
        if (gg.spaceclient.font.FontStyle.isKnown(id)) fontStyle = id;
    }

    public int accentColor() {
        return gg.spaceclient.ui.Theme.accent();
    }

    /**
     * The accent somebody chose on the wheel, or 0 if they never did.
     *
     * Both shipped defaults - the old violet and the near white of 1.7x - count
     * as never chosen, so they get the palette's own indigo instead: a near
     * white accent on the light palette would be invisible.
     */
    public int pickedAccent() {
        int stored = accent.get();
        return stored == LEGACY_ACCENT || stored == NEUTRAL_ACCENT ? 0 : stored;
    }

    /**
     * LIGHT or DARK: which palette the menus draw in. Light by default, the
     * same as the launcher.
     */
    private String uiTheme = "LIGHT";

    public String uiTheme() { return uiTheme; }

    /**
     * Which notifications appear top right, by kind (Notifications.Kind):
     * all on until somebody switches one off.
     */
    private final java.util.Set<String> mutedNotices = new java.util.HashSet<>();

    public boolean notifies(String kind) { return !mutedNotices.contains(kind); }

    /** Whether the camera turns round while you play an emote, so you see it. */
    private boolean emoteCamera = true;

    public boolean emoteCamera() { return emoteCamera; }

    public void setEmoteCamera(boolean value) { emoteCamera = value; }

    public void setNotifies(String kind, boolean on) {
        if (on) mutedNotices.remove(kind); else mutedNotices.add(kind);
    }

    public void setUiTheme(String value) {
        uiTheme = "DARK".equals(value) ? "DARK" : "LIGHT";
        gg.spaceclient.ui.Theme.sync();
    }

    public void toggleUiTheme() { setUiTheme("DARK".equals(uiTheme) ? "LIGHT" : "DARK"); }
    public ColorSetting accentSetting() { return accent; }

    public void cycleBackground() {
        int index = BACKGROUND_STYLES.indexOf(backgroundStyle);
        backgroundStyle = BACKGROUND_STYLES.get((index + 1) % BACKGROUND_STYLES.size());
    }

    public int red()   { return accent.getRed(); }
    public int green() { return accent.getGreen(); }
    public int blue()  { return accent.getBlue(); }

    public void setChannels(int r, int g, int b) {
        accent.setComponents(255, r, g, b);
    }

    public void save(JsonObject json) {
        json.addProperty("background_style", backgroundStyle);
        json.addProperty("accent_color", accent.get());
        json.addProperty("font_style", fontStyle);
        json.addProperty("inter_offered", interOffered);
        json.addProperty("custom_menu", customMenu);
        json.addProperty("menu_scale", menuScale);
        json.addProperty("ui_theme", uiTheme);
        com.google.gson.JsonArray muted = new com.google.gson.JsonArray();
        for (String kind : mutedNotices) muted.add(kind);
        json.add("muted_notices", muted);
        json.addProperty("emote_camera", emoteCamera);
    }

    public void load(JsonObject json) {
        if (json.has("background_style")) {
            String value = json.get("background_style").getAsString();
            if (BACKGROUND_STYLES.contains(value)) backgroundStyle = value;
        }
        if (json.has("custom_menu")) customMenu = json.get("custom_menu").getAsBoolean();
        if (json.has("menu_scale")) {
            int value = json.get("menu_scale").getAsInt();
            for (int allowed : MENU_SCALES) if (allowed == value) menuScale = value;
        }
        if (json.has("ui_theme")) setUiTheme(json.get("ui_theme").getAsString());
        if (json.has("emote_camera")) emoteCamera = json.get("emote_camera").getAsBoolean();
        if (json.has("muted_notices") && json.get("muted_notices").isJsonArray()) {
            mutedNotices.clear();
            for (var e : json.getAsJsonArray("muted_notices")) mutedNotices.add(e.getAsString());
        }
        if (json.has("accent_color")) {
            accent.set(json.get("accent_color").getAsInt());
        }
        // setFontStyle rather than a plain assignment, so an id from a build
        // that had a style this one does not falls back to Minecraft's font
        // instead of naming a pack that will never be found.
        if (json.has("font_style")) {
            setFontStyle(json.get("font_style").getAsString());
        }
        // Inter became the default in 1.76.0. A config saved before that has
        // Minecraft's font only because there was no other default; it moves
        // over once, and whatever is picked after that stays.
        interOffered = json.has("inter_offered") && json.get("inter_offered").getAsBoolean();
        if (!interOffered) {
            if (gg.spaceclient.font.FontStyle.DEFAULT.equals(fontStyle)) fontStyle = gg.spaceclient.font.FontStyle.INTER;
            interOffered = true;
        }
    }
}
