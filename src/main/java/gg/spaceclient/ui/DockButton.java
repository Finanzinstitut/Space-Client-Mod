package gg.spaceclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * One entry in the menu's dock on the left: a drawn icon over a short word.
 * The picked one sits on an accent tile; the others light up under the
 * pointer.
 */
public class DockButton extends Button {

    public enum Icon { MODULES, TOOLS, PROFILE, CLIENT, EMOTE, SUN, MOON, BELL }

    private final Supplier<Icon> icon;
    private final Supplier<String> label;
    private final BooleanSupplier picked;
    private float hover = 0f;
    private float pick = 0f;

    public DockButton(int x, int y, int w, int h, Supplier<Icon> icon, Supplier<String> label,
                      BooleanSupplier picked, Runnable onPress) {
        super(x, y, w, h, Component.empty(), b -> onPress.run(), DEFAULT_NARRATION);
        this.icon = icon;
        this.label = label;
        this.picked = picked;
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
        hover = Ease.approach(hover, isHovered() ? 1f : 0f, 0.3f, delta);
        pick = Ease.approach(pick, picked.getAsBoolean() ? 1f : 0f, 0.3f, delta);

        int x = getX(), y = getY();
        int tile = Math.min(width - 8, 30);
        int tx = x + (width - tile) / 2, ty = y + 2;
        int bg = Ease.color(Ease.color(Theme.SIDEBAR, Theme.CHIP_HOVER, hover), Theme.accent(), pick);
        if (pick > 0.02f || hover > 0.02f) Glass.flat(graphics, tx, ty, tile, tile, bg, 9);

        int ink = Ease.color(Ease.color(Theme.ICON, Theme.TEXT, hover), Theme.TEXT_ON_ACCENT, pick);
        drawIcon(graphics, icon.get(), tx + tile / 2, ty + tile / 2, ink);

        var font = Minecraft.getInstance().font;
        String text = label.get();
        float s = 0.75f;
        int w = Math.round(font.width(text) * s);
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(x + (width - w) / 2f, ty + tile + 3);
            graphics.pose().scale(s, s);
            graphics.text(font, text, 0, 0, Ease.color(Theme.TEXT_DIM, Theme.TEXT, Math.max(hover, pick)), false);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    /** Small icons from rectangles, centred on cx, cy, about 12 pixels across. */
    static void drawIcon(GuiGraphicsExtractor g, Icon icon, int cx, int cy, int c) {
        switch (icon) {
            case MODULES -> {
                for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
                    int x = cx - 6 + i * 7, y = cy - 6 + j * 7;
                    g.fill(x, y, x + 5, y + 5, c);
                }
            }
            case TOOLS -> {
                // A wrench: a ring and a handle
                g.fill(cx - 6, cy - 6, cx - 1, cy - 5, c);
                g.fill(cx - 6, cy - 6, cx - 5, cy - 1, c);
                g.fill(cx - 2, cy - 6, cx - 1, cy - 3, c);
                g.fill(cx - 6, cy - 2, cx - 3, cy - 1, c);
                for (int k = 0; k < 7; k++) g.fill(cx - 2 + k, cy - 2 + k, cx + k, cy + k, c);
            }
            case PROFILE -> {
                g.fill(cx - 2, cy - 6, cx + 3, cy - 1, c);
                g.fill(cx - 5, cy + 1, cx + 6, cy + 6, c);
                g.fill(cx - 4, cy, cx + 5, cy + 1, c);
            }
            case CLIENT -> {
                // A gear: a ring with teeth
                g.fill(cx - 4, cy - 4, cx + 5, cy + 5, c);
                g.fill(cx - 1, cy - 6, cx + 2, cy + 7, c);
                g.fill(cx - 6, cy - 1, cx + 7, cy + 2, c);
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF000000 | (Theme.SIDEBAR & 0xFFFFFF));
            }
            case EMOTE -> {
                // A smiling face
                g.fill(cx - 5, cy - 5, cx + 6, cy - 4, c);
                g.fill(cx - 5, cy + 5, cx + 6, cy + 6, c);
                g.fill(cx - 6, cy - 4, cx - 5, cy + 5, c);
                g.fill(cx + 6, cy - 4, cx + 7, cy + 5, c);
                g.fill(cx - 3, cy - 2, cx - 1, cy, c);
                g.fill(cx + 2, cy - 2, cx + 4, cy, c);
                g.fill(cx - 3, cy + 2, cx + 4, cy + 3, c);
            }
            case SUN -> {
                g.fill(cx - 3, cy - 3, cx + 4, cy + 4, c);
                g.fill(cx, cy - 7, cx + 1, cy - 5, c);
                g.fill(cx, cy + 6, cx + 1, cy + 8, c);
                g.fill(cx - 7, cy, cx - 5, cy + 1, c);
                g.fill(cx + 6, cy, cx + 8, cy + 1, c);
            }
            case MOON -> {
                g.fill(cx - 4, cy - 5, cx + 2, cy + 6, c);
                g.fill(cx - 5, cy - 3, cx - 4, cy + 4, c);
                g.fill(cx + 2, cy - 4, cx + 4, cy - 2, c);
                g.fill(cx + 2, cy + 3, cx + 4, cy + 5, c);
            }
            case BELL -> {
                g.fill(cx - 4, cy - 4, cx + 5, cy + 3, c);
                g.fill(cx - 2, cy - 6, cx + 3, cy - 4, c);
                g.fill(cx - 6, cy + 3, cx + 7, cy + 4, c);
                g.fill(cx - 1, cy + 5, cx + 2, cy + 7, c);
            }
        }
    }
}
