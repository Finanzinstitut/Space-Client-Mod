package gg.spaceclient.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/**
 * One place to go, in the menu's Tools, Profile and Client tabs: a title, one
 * line saying what is there, and an arrow. The same plate as a module card,
 * so the tabs read as one menu.
 */
public class MenuTile extends Button {

    private final Supplier<String> title;
    private final String detail;
    private float hover = 0f;

    public MenuTile(int x, int y, int width, int height, Supplier<String> title, String detail, Runnable onPress) {
        super(x, y, width, height, Component.empty(), button -> onPress.run(), DEFAULT_NARRATION);
        this.title = title;
        this.detail = detail;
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
        var font = Minecraft.getInstance().font;
        int x = getX(), y = getY();

        Glass.pill(graphics, x, y, width, height, Ease.color(Theme.CARD, Theme.CARD_HOVER, hover), 8);

        int room = width - 32;
        graphics.text(font, ToggleRow.fit(font, title.get(), room), x + 12, y + 9,
                Ease.color(Theme.TEXT, Theme.LABEL_HOVER, hover), false);
        graphics.text(font, ToggleRow.fit(font, detail, room), x + 12, y + 22, Theme.TEXT_DIM, false);

        // An arrow that steps forward on hover: this opens something
        int ax = x + width - 16 + Math.round(hover * 2f);
        int ay = y + height / 2;
        int c = Ease.color(Theme.OFF, Theme.accent(), hover);
        graphics.fill(ax, ay - 3, ax + 1, ay - 2, c);
        graphics.fill(ax + 1, ay - 2, ax + 2, ay - 1, c);
        graphics.fill(ax + 2, ay - 1, ax + 3, ay + 1, c);
        graphics.fill(ax + 1, ay + 1, ax + 2, ay + 2, c);
        graphics.fill(ax, ay + 2, ax + 1, ay + 3, c);
    }
}
