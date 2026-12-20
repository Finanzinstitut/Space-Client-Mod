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
     * Pixels per unit for the Space Client screens.
     *
     * Normal is the largest whole number that leaves about 400 units of height
     * (2 at 1080p, 3 at 1440p), so the font stays sharp. The other sizes are
     * steps away from that, not other canvas heights: a canvas height was
     * floored to the same whole number as Normal on most screens, which is why
     * "Small" used to look exactly like "Normal".
     */
    public static float pixels() {
        var window = Minecraft.getInstance().getWindow();
        float fit = Math.min(window.getHeight() / 400f, window.getWidth() / (400f * 16f / 9f));
        float normal = fit >= 2f ? (float) Math.floor(fit) : Math.max(1f, fit);
        int setting = gg.spaceclient.SpaceClient.getSettings() == null
                ? 100 : gg.spaceclient.SpaceClient.getSettings().menuScale();
        float p = switch (setting) {
            case 85 -> normal * 0.8f;                                    // Small
            case 60 -> normal * 0.65f;                                   // Tiny
            case 70 -> Math.min(normal + 1f, window.getHeight() / 330f); // Large
            default -> normal;
        };
        // Quarter steps: fine enough to differ, coarse enough to stay tidy
        p = Math.round(p * 4f) / 4f;
        return Math.max(1f, p);
    }

    /** The name of the current size, for the menu. */
    public static String sizeName() {
        return switch (gg.spaceclient.SpaceClient.getSettings().menuScale()) {
            case 85 -> "Small";
            case 60 -> "Tiny";
            case 70 -> "Large";
            default -> "Normal";
        };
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

    private static boolean drawing = false;

    /** True while a Space Client screen is drawing itself at its own scale (ScreenScaleMixin). */
    public static boolean drawing() { return drawing; }

    public static void setDrawing(boolean on) { drawing = on; }

    public static boolean active() {
        return applies(gg.spaceclient.compat.Screens.current()) && factor() != 1f;
    }
}
