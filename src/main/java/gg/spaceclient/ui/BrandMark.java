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

        int cx = x + size / 2;
        int cy = y + size / 2;
        int arm = Math.max(3, size * 3 / 10);
        // The spark: two tapering strokes crossing in the middle
        for (int i = 0; i <= arm; i++) {
            int half = i < arm / 3 ? 1 : 0;
            graphics.fill(cx - half, cy - arm + i, cx + 1 + half, cy - arm + i + 1, 0xFFFFFFFF);
            graphics.fill(cx - half, cy + arm - i, cx + 1 + half, cy + arm - i + 1, 0xFFFFFFFF);
            graphics.fill(cx - arm + i, cy - half, cx - arm + i + 1, cy + 1 + half, 0xFFFFFFFF);
            graphics.fill(cx + arm - i, cy - half, cx + arm - i + 1, cy + 1 + half, 0xFFFFFFFF);
        }
        graphics.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFFFFF);
    }

    private BrandMark() {}
}
