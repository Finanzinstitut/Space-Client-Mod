package gg.spaceclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * One settings destination, as a tile with a drawn mark and a line of what it
 * is for.
 *
 * The subtitle is the point. "Video" and "Controls" are learned labels rather
 * than descriptive ones, and everyone has opened three of them looking for one
 * setting. A line saying what lives inside turns a guess into a read.
 */
public class SettingsTile extends Button {

    public enum Mark { SCREEN, SOUND, KEYS, LANGUAGE, SKIN, PACKS, CLIENT, HUD, INFO }

    private final String title;
    private final String subtitle;
    private final Mark mark;

    private float hover = 0f;
    private float appear = 0f;

    /**
     * Whether this tile is the one currently in force, or null when the idea
     * does not apply.
     *
     * Added so the account list can be built out of these instead of a second
     * kind of row: an account list has to show which account you are actually
     * playing as, and a destination tile has nothing to be current about. Null
     * rather than a constant false so the two cases stay distinguishable.
     */
    private java.util.function.BooleanSupplier selected = null;

    public SettingsTile(int x, int y, int width, int height,
                        String title, String subtitle, Mark mark, Runnable onPress) {
        super(x, y, width, height, Component.empty(),
                btn -> { if (((SettingsTile) btn).appear > 0.5f) onPress.run(); },
                DEFAULT_NARRATION);
        this.title = title;
        this.subtitle = subtitle;
        this.mark = mark;
    }

    public void setAppear(float value) {
        this.appear = Ease.clamp01(value);
    }

    /** Marks this tile as showing a state rather than leading somewhere. */
    public SettingsTile withSelected(java.util.function.BooleanSupplier selected) {
        this.selected = selected;
        return this;
    }

    @Override
    public void setFocused(boolean focused) { super.setFocused(false); }

    @Override
    public boolean isFocused() { return false; }

    public net.minecraft.client.gui.ComponentPath nextFocusPath(
            net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
        return null;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (appear <= 0.01f) return;

        hover = Ease.approach(hover, isHovered() ? 1f : 0f, 0.25f, Math.max(delta, 0.1f));

        float in = Ease.outCubic(appear);
        int alpha = Math.round(255 * in);

        // Grows into place from slightly small, which reads as a tile landing
        // rather than a rectangle switching on
        int shrink = Math.round((1f - in) * 6f);
        int x1 = getX() + shrink;
        int y1 = getY() + shrink;
        int w = this.width - shrink * 2;
        int h = this.height - shrink * 2;

        boolean current = selected != null && selected.getAsBoolean();

        // A tile that is in force reads as hovered even when it is not, so the
        // one you are using is the bright one on the screen whatever the mouse
        // is doing. Taking the larger of the two rather than overriding, or
        // pointing at it would make it duller than its neighbours.
        float lit = current ? Math.max(hover, 1f) : hover;

        Glass.pill(graphics, x1, y1, w, h,
                MenuIcon.scaleAlpha(Ease.color(Theme.ROW, Theme.ROW_HOVER, lit), alpha), 8);

        int ink = MenuIcon.scaleAlpha(Ease.color(Theme.ICON, Theme.CYAN, lit), alpha);
        drawMark(graphics, x1 + 26, y1 + h / 2, ink);

        var font = Minecraft.getInstance().font;
        int textX = x1 + 50;

        // Cut to what the tile has room for. Neither line was ever measured,
        // so a long subtitle simply carried on past the right edge and over
        // whatever sat beside it.
        int room = x1 + w - textX - 10;

        graphics.text(font, ToggleRow.fit(font, title, room),
                textX, y1 + h / 2 - font.lineHeight - 1,
                MenuIcon.scaleAlpha(Ease.color(Theme.TEXT, Theme.LABEL_HOVER, lit), alpha), false);

        graphics.text(font, ToggleRow.fit(font, subtitle, room),
                textX, y1 + h / 2 + 2,
                MenuIcon.scaleAlpha(Theme.TEXT_DIM, alpha), false);

        if (lit > 0.01f) {
            int edge = MenuIcon.scaleAlpha(Theme.CYAN, Math.round(alpha * lit));
            graphics.fill(x1 + 6, y1 + h - 1, x1 + w - 6, y1 + h, edge);
        }
    }

    private void drawMark(GuiGraphicsExtractor graphics, int cx, int cy, int colour) {
        switch (mark) {
            case SCREEN -> {
                outline(graphics, cx - 9, cy - 7, cx + 9, cy + 5, colour);
                graphics.fill(cx - 4, cy + 6, cx + 4, cy + 8, colour);
            }
            case SOUND -> {
                graphics.fill(cx - 8, cy - 3, cx - 4, cy + 3, colour);
                for (int i = 0; i < 5; i++) {
                    graphics.fill(cx - 4 + i, cy - 3 - i, cx - 3 + i, cy + 4 + i, colour);
                }
                MenuIcon.ringOutline(graphics, cx + 3, cy, 6, colour);
            }
            case KEYS -> {
                for (int row = 0; row < 2; row++) {
                    for (int col = 0; col < 3; col++) {
                        graphics.fill(cx - 9 + col * 7, cy - 6 + row * 7,
                                cx - 4 + col * 7, cy - 1 + row * 7, colour);
                    }
                }
            }
            case LANGUAGE -> {
                MenuIcon.ringOutline(graphics, cx, cy, 8, colour);
                graphics.fill(cx - 7, cy, cx + 7, cy + 1, colour);
                graphics.fill(cx, cy - 7, cx + 1, cy + 7, colour);
            }
            case SKIN -> {
                MenuIcon.circle(graphics, cx, cy - 4, 4, colour);
                for (int row = 0; row < 4; row++) {
                    graphics.fill(cx - 3 - row, cy + 2 + row, cx + 4 + row, cy + 3 + row, colour);
                }
            }
            case PACKS -> {
                for (int i = 0; i < 3; i++) {
                    outline(graphics, cx - 8 + i * 2, cy - 8 + i * 5,
                            cx + 8 - i * 2, cy - 2 + i * 5, colour);
                }
            }
            case CLIENT -> BrandMark.draw(graphics, cx - 9, cy - 9, 18);
            case HUD -> {
                outline(graphics, cx - 9, cy - 7, cx + 9, cy + 7, colour);
                graphics.fill(cx - 6, cy - 4, cx - 1, cy - 2, colour);
                graphics.fill(cx - 6, cy, cx + 3, cy + 2, colour);
            }
            case INFO -> {
                MenuIcon.ringOutline(graphics, cx, cy, 8, colour);
                graphics.fill(cx - 1, cy - 5, cx + 1, cy - 3, colour);
                graphics.fill(cx - 1, cy - 1, cx + 1, cy + 5, colour);
            }
        }
    }

    private static void outline(GuiGraphicsExtractor graphics,
                                int x1, int y1, int x2, int y2, int colour) {
        graphics.fill(x1, y1, x2, y1 + 1, colour);
        graphics.fill(x1, y2 - 1, x2, y2, colour);
        graphics.fill(x1, y1, x1 + 1, y2, colour);
        graphics.fill(x2 - 1, y1, x2, y2, colour);
    }
}
