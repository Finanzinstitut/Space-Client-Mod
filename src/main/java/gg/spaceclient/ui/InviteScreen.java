package gg.spaceclient.ui;

import gg.spaceclient.net.Friends;
import gg.spaceclient.net.Invites;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Sends the hosted world's address to friends, one by one or all at once. */
public class InviteScreen extends Screen {
    private static final int PANEL_W = 300;
    private static final int ROW_H = 24;
    private static final int GAP = 4;

    private final Screen parent;
    private final Set<String> invited = new HashSet<>();
    private int first = 0;

    public InviteScreen(Screen parent) {
        super(Component.literal("Invite"));
        this.parent = parent;
    }

    private int panelLeft() { return (this.width - PANEL_W) / 2; }

    private int rowsThatFit() { return Math.max(1, (this.height - 96 - 70) / (ROW_H + GAP)); }

    @Override
    protected void init() {
        Friends.refreshSoon();
        int left = panelLeft();
        int y = 90;
        List<Friends.Person> friends = Friends.friends();
        int rows = rowsThatFit();
        first = Math.max(0, Math.min(first, Math.max(0, friends.size() - rows)));

        for (int i = first; i < Math.min(friends.size(), first + rows); i++) {
            Friends.Person friend = friends.get(i);
            this.addRenderableWidget(new FlatButton(left, y, PANEL_W, ROW_H,
                    () -> invited.contains(friend.uuid()) ? friend.name() + "  \u2713 eingeladen" : friend.name(),
                    () -> invited.contains(friend.uuid()),
                    () -> { if (Invites.invite(friend)) invited.add(friend.uuid()); }).asAction());
            y += ROW_H + GAP;
        }

        int half = (PANEL_W - 8) / 2;
        int bottom = this.height - 46;
        this.addRenderableWidget(new FlatButton(left, bottom - ROW_H - 6, PANEL_W, ROW_H,
                () -> "Alle einladen (" + friends.size() + ")",
                () -> !friends.isEmpty() && invited.size() >= friends.size(),
                () -> { for (var f : Friends.friends()) if (Invites.invite(f)) invited.add(f.uuid()); }).asAction());
        this.addRenderableWidget(new FlatButton(left, bottom, PANEL_W, ROW_H,
                () -> "Back", () -> false, this::onClose).asAction());
    }

    private boolean scrollBy(double amount) {
        int before = first;
        first = Math.max(0, first - (int) Math.signum(amount));
        if (first != before || amount < 0) this.rebuildWidgets();
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) { return scrollBy(scrollY); }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) { return scrollBy(amount); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Backdrop.draw(graphics, this.width, this.height);
        int left = panelLeft();
        Glass.pill(graphics, left - 18, 20, PANEL_W + 36, this.height - 40, Theme.PANEL, 12);
        BrandMark.draw(graphics, left, 34, 24);
        graphics.text(this.font, "FREUNDE EINLADEN", left + 34, 38, Theme.CYAN, false);
        graphics.text(this.font, "Sie bekommen eine Nachricht mit Beitreten-Knopf",
                left + 34, 50, Theme.TEXT_DIM, false);
        graphics.fill(left, 74, left + PANEL_W, 75, Theme.BORDER);
        if (Friends.friends().isEmpty()) {
            graphics.text(this.font, Friends.signedIn() ? "Noch keine Freunde." : "Nicht bei den Freunden angemeldet.",
                    left, 92, Theme.TEXT_DIM, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() { gg.spaceclient.compat.Screens.set(parent); }

    @Override
    public boolean isPauseScreen() { return false; }
}
