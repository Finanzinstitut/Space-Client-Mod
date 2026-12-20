package gg.spaceclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.IntSupplier;

/** One big entry of the quick menu: an icon on an accent square, a name and a line under it. */
public class QuickTile extends Button {
    private final DockButton.Icon icon;
    private final String title;
    private final String line;
    private final IntSupplier badge;
    private float hover = 0f;

    public QuickTile(int x, int y, int w, int h, DockButton.Icon icon, String title, String line,
                     IntSupplier badge, Runnable onPress) {
        super(x, y, w, h, Component.literal(title), b -> onPress.run(), DEFAULT_NARRATION);
        this.icon = icon;
        this.title = title;
        this.line = line;
        this.badge = badge;
    }

    private static String fit(net.minecraft.client.gui.Font font, String text, int room) {
        if (font.width(text) <= room) return text;
        while (text.length() > 1 && font.width(text + "..") > room) text = text.substring(0, text.length() - 1);
        return text + "..";
    }

    @Override
    public void setFocused(boolean focused) { super.setFocused(false); }

    @Override
    public boolean isFocused() { return false; }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        hover = Ease.approach(hover, isHovered() ? 1f : 0f, 0.3f, delta);
        int x = getX(), y = getY(), w = this.width, h = this.height;
        int lift = Math.round(hover * 2);
        Glass.pill(graphics, x, y - lift, w, h, Ease.color(Theme.CARD, Theme.CARD_HOVER, hover) | 0xFF000000, 12);

        int tile = 26;
        int tx = x + 12, ty = y - lift + (h - tile) / 2;
        Glass.flat(graphics, tx, ty, tile, tile, Ease.color(Theme.accentDim() | 0xFF000000, Theme.accent(), hover), 8);
        DockButton.drawIcon(graphics, icon, tx + tile / 2, ty + tile / 2,
                Ease.color(Theme.accent(), Theme.TEXT_ON_ACCENT, hover));

        var font = Minecraft.getInstance().font;
        int textX = tx + tile + 10;
        int room = x + w - 8 - textX;
        graphics.text(font, fit(font, title, room), textX, y - lift + h / 2 - 10, Theme.TEXT, false);
        graphics.text(font, fit(font, line, room), textX, y - lift + h / 2 + 2, Theme.TEXT_DIM, false);

        int count = badge.getAsInt();
        if (count > 0) {
            String n = count > 9 ? "9+" : String.valueOf(count);
            int bw = Math.max(14, font.width(n) + 8);
            Glass.flat(graphics, x + w - bw - 8, y - lift + 8, bw, 14, 0xFFEF4444, 7);
            graphics.text(font, n, x + w - bw - 8 + (bw - font.width(n)) / 2, y - lift + 11, 0xFFFFFFFF, false);
        }
    }
}
