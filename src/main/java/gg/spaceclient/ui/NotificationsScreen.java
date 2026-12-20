package gg.spaceclient.ui;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.render.Notifications;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Which notifications appear top right, one switch per kind, and a test. */
public class NotificationsScreen extends Screen {

    private static final int ROW_H = 30;
    private static final int GAP = 6;
    private static final int PANEL_W = 320;

    private static final String[][] KINDS = {
            {"REQUEST", "Freundschaftsanfragen", "Wenn dir jemand eine Anfrage schickt"},
            {"ACCEPTED", "Anfrage angenommen", "Wenn jemand deine Anfrage annimmt"},
            {"MESSAGE", "Nachrichten", "Neue Nachrichten von Freunden und Gruppen"},
            {"ONLINE", "Freunde online", "Wenn ein Freund mit Space Client zu spielen beginnt"},
            {"RANK", "Rang", "Wenn sich dein Rang ändert"},
            {"EMOTE", "Emotes", "Wenn ein Freund in deiner Nähe ein Emote macht"},
    };

    private final Screen parent;

    public NotificationsScreen(Screen parent) {
        super(Component.literal("Notifications"));
        this.parent = parent;
    }

    private int panelLeft() { return (this.width - PANEL_W) / 2; }

    @Override
    protected void init() {
        var settings = SpaceClient.getSettings();
        int left = panelLeft();
        int y = 86;
        for (String[] kind : KINDS) {
            String id = kind[0];
            this.addRenderableWidget(new ToggleRow(left, y, PANEL_W, ROW_H,
                    () -> kind[1], kind[2],
                    () -> settings.notifies(id),
                    () -> {
                        settings.setNotifies(id, !settings.notifies(id));
                        SpaceClient.getConfigManager().save();
                    }));
            y += ROW_H + GAP;
        }
        y += 4;
        this.addRenderableWidget(new FlatButton(left, y, (PANEL_W - GAP) / 2, 24,
                () -> "Test-Benachrichtigung", () -> false,
                () -> Notifications.show(Notifications.Kind.INFO, "So sieht's aus",
                        "Benachrichtigungen erscheinen hier oben")).asAction());
        this.addRenderableWidget(new FlatButton(left + (PANEL_W + GAP) / 2, y, (PANEL_W - GAP) / 2, 24,
                () -> "Back", () -> false, this::onClose).asAction());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Backdrop.draw(graphics, this.width, this.height);
        int left = panelLeft();
        Glass.pill(graphics, left - 18, 20, PANEL_W + 36, this.height - 40, Theme.PANEL, 12);
        BrandMark.draw(graphics, left, 34, 24);
        graphics.text(this.font, "BENACHRICHTIGUNGEN", left + 34, 38, Theme.CYAN, false);
        graphics.text(this.font, "Was oben rechts erscheinen darf", left + 34, 50, Theme.TEXT_DIM, false);
        graphics.fill(left, 72, left + PANEL_W, 73, Theme.BORDER);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        // Shown here too, so the test lands somewhere visible over the screen
        Notifications.draw(graphics, this.width, this.height);
    }

    @Override
    public void onClose() {
        gg.spaceclient.compat.Screens.set(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
