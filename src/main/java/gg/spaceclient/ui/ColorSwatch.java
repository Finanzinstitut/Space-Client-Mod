package gg.spaceclient.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.IntSupplier;

/** One ready-made colour: a small rounded square, ringed when it is the one in use. */
public class ColorSwatch extends Button {
    private final int rgb;
    private final IntSupplier current;
    private float hover = 0f;

    public ColorSwatch(int x, int y, int size, int rgb, IntSupplier current, Runnable onPress) {
        super(x, y, size, size, Component.empty(), b -> onPress.run(), DEFAULT_NARRATION);
        this.rgb = rgb & 0xFFFFFF;
        this.current = current;
    }

    public int rgb() { return rgb; }

    @Override
    public void setFocused(boolean focused) { super.setFocused(false); }

    @Override
    public boolean isFocused() { return false; }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        hover = Ease.approach(hover, isHovered() ? 1f : 0f, 0.35f, delta);
        int x = getX(), y = getY(), s = this.width;
        boolean picked = (current.getAsInt() & 0xFFFFFF) == rgb;
        if (picked || hover > 0.05f) {
            int ring = picked ? Theme.accent() : Theme.ink(Math.round(110 * hover));
            Glass.flat(graphics, x - 2, y - 2, s + 4, s + 4, ring, (s + 4) / 2 - 1);
            Glass.flat(graphics, x - 1, y - 1, s + 2, s + 2, Theme.PANEL | 0xFF000000, (s + 2) / 2 - 1);
        }
        // A hairline so white and the palette's near-white still read as squares
        Glass.flat(graphics, x, y, s, s, Theme.ink(40), s / 2 - 1);
        Glass.flat(graphics, x + 1, y + 1, s - 2, s - 2, 0xFF000000 | rgb, s / 2 - 2);
    }
}
