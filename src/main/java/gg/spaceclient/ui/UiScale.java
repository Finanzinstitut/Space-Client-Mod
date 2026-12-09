package gg.spaceclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The size Space Client's own screens are drawn at, apart from the game's
 * GUI scale.
 *
 * The game's scale is chosen for the hotbar: at 1920x1080 "auto" is 4, which
 * leaves a screen 480 units wide. The client's menus were laid out for more
 * than that, so at the most common resolution they ran off the edges and
 * their buttons overlapped. Here every Space Client screen gets a canvas of
 * of about 400 units tall (the size setting moves that), drawn at a whole
 * number of pixels per unit so the font stays sharp: 2 at 1080p, 3 at 1440p.
 *
 * Applied by ScreenScaleMixin (layout and drawing) and MouseScaleMixin (the
 * pointer), so a screen does nothing itself - it is simply laid out in a
 * bigger, sharper space. The HUD editor keeps the game's scale: what it
 * places has to line up with the HUD as it is really drawn.
 */
public final class UiScale {

    private UiScale() {}

    /**
     * The canvas height the menu-size setting asks for. Smaller canvas, bigger
     * menu. The stored values are the old percentages: 100 normal, 85 small,
     * 70 large.
     */
    private static float canvasHeight() {
        int setting = gg.spaceclient.SpaceClient.getSettings() == null
                ? 100 : gg.spaceclient.SpaceClient.getSettings().menuScale();
        if (setting >= 100) return 400f;
        if (setting >= 85) return 480f;
        return 330f;
    }

    /**
     * Pixels per unit for the Space Client screens. A whole number wherever
     * there is room for at least two, so the font stays sharp (2 at 1080p, 3
     * at 1440p); between one and two it may be a fraction, or a laptop screen
     * would get either a giant menu or a tiny one.
     */
    public static float pixels() {
        var window = Minecraft.getInstance().getWindow();
        float tall = canvasHeight();
        float p = Math.min(window.getHeight() / tall, window.getWidth() / (tall * 16f / 9f));
        if (p >= 2f) return (float) Math.floor(p);
        return Math.max(1f, p);
    }

    /** The name of the current size, for the menu. */
    public static String sizeName() {
        int setting = gg.spaceclient.SpaceClient.getSettings().menuScale();
        return setting >= 100 ? "Normal" : setting >= 85 ? "Small" : "Large";
    }

    /** How much smaller than the game's scale: 1 when they agree. */
    public static float factor() {
        double game = Minecraft.getInstance().getWindow().getGuiScale();
        if (game <= 0) return 1f;
        return (float) (pixels() / game);
    }

    /** Whether a screen is one of ours and drawn on its own canvas. */
    public static boolean applies(Screen screen) {
        if (screen == null) return false;
        if (screen instanceof HudEditorScreen) return false;
        String name = screen.getClass().getName();
        return name.startsWith("gg.spaceclient.ui.");
    }

    public static boolean active() {
        return applies(gg.spaceclient.compat.Screens.current()) && factor() != 1f;
    }
}
