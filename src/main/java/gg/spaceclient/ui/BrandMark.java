package gg.spaceclient.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The Space Client mark: a rounded square in the accent with a four-pointed
 * spark in it - the same mark the launcher shows in its top bar.
 */
public final class BrandMark {

    public static void draw(GuiGraphicsExtractor graphics, int x, int y, int size) {
        Glass.flat(graphics, x, y, size, size, Theme.accent(), Math.max(3, size / 3));
        // A violet wash over the lower half, so the square reads as a gradient
        Glass.flat(graphics, x, y + size / 2, size, size - size / 2, 0x557C3AED, Math.max(3, size / 3));

        // The spark: a four-pointed star with concave sides, row by row
        int cx = x + size / 2;
        int cy = y + size / 2;
        int arm = Math.max(3, size * 3 / 10);
        for (int dy = -arm; dy <= arm; dy++) {
            float t = 1f - Math.abs(dy) / (float) arm;
            int half = Math.round(arm * t * t * t);
            if (dy == 0) half = arm;
            graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, 0xFFFFFFFF);
        }
    }

    private BrandMark() {}
}
