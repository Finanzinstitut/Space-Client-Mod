package gg.spaceclient.ui;

import gg.spaceclient.net.Friends;
import gg.spaceclient.net.Invites;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * What Right Shift opens first: a small card in the middle of the screen with
 * the few places people actually go - the full mod menu, friends, emotes and
 * sharing the world - and any invitation waiting to be accepted.
 */
public class QuickMenuScreen extends Screen {
    private static final int PANEL_W = 300;
    private static final int TILE_H = 52;
    private static final int GAP = 8;
    private static final int INVITE_H = 24;

    private float shown = 0f;

    public QuickMenuScreen() {
        super(Component.literal("Space Client"));
    }

    private List<Invites.Invite> invites() { return Invites.open(); }

    private int panelH() {
        int n = Math.min(2, invites().size());
        return 58 + n * (INVITE_H + GAP) + 2 * TILE_H + GAP + 30;
    }

    private int panelX() { return (this.width - PANEL_W) / 2; }

    private int panelY() { return (this.height - panelH()) / 2; }

    @Override
    protected void init() {
        Friends.wake();
        Minecraft mc = Minecraft.getInstance();
        int x = panelX(), y = panelY() + 50;
        int half = (PANEL_W - 24 - GAP) / 2;
        int left = x + 12, right = left + half + GAP;

        for (Invites.Invite invite : invites().subList(0, Math.min(2, invites().size()))) {
            this.addRenderableWidget(new FlatButton(left, y, PANEL_W - 24 - 64 - GAP, INVITE_H,
                    () -> invite.fromName() + " lädt dich ein", () -> true, () -> { }).asAction());
            this.addRenderableWidget(new FlatButton(left + PANEL_W - 24 - 64, y, 64, INVITE_H,
                    () -> "Beitreten", () -> true, () -> Invites.join(invite)).compact());
            y += INVITE_H + GAP;
        }

        this.addRenderableWidget(new QuickTile(left, y, half, TILE_H, DockButton.Icon.MODULES,
                "Mod-Menü", "Module & HUD", () -> 0,
                () -> gg.spaceclient.compat.Screens.set(new SpaceMenuScreen())));
        this.addRenderableWidget(new QuickTile(right, y, half, TILE_H, DockButton.Icon.PROFILE,
                "Freunde", Friends.signedIn() ? Friends.friends().size() + " Freunde" : "Liste und Chat",
                () -> Friends.unreadTotal() + Friends.waitingCount(),
                () -> gg.spaceclient.compat.Screens.set(new FriendsScreen(this))));
        y += TILE_H + GAP;

        boolean inWorld = mc.player != null;
        this.addRenderableWidget(new QuickTile(left, y, half, TILE_H, DockButton.Icon.EMOTE,
                "Emotes", inWorld ? "Rad öffnen (B)" : "Nur in einer Welt", () -> 0,
                () -> { if (mc.player != null) gg.spaceclient.compat.Screens.set(new EmoteWheelScreen()); }));
        boolean singleplayer = mc.getSingleplayerServer() != null;
        if (singleplayer) {
            this.addRenderableWidget(new QuickTile(right, y, half, TILE_H, DockButton.Icon.TOOLS,
                    "Welt teilen", gg.spaceclient.host.WorldHost.isHosting() ? "Offen · Einladen" : "Für Freunde",
                    () -> 0, () -> gg.spaceclient.compat.Screens.set(new HostWorldScreen(this))));
        } else {
            this.addRenderableWidget(new QuickTile(right, y, half, TILE_H, DockButton.Icon.CLIENT,
                    "Einstellungen", "Video, Sound", () -> 0,
                    () -> gg.spaceclient.compat.Screens.set(new SettingsHubScreen(this))));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        shown = Ease.approach(shown, 1f, 0.25f, delta);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            graphics.fill(0, 0, this.width, this.height, MenuIcon.scaleAlpha(Theme.SCRIM, Math.round(200 * shown)));
        } else {
            Backdrop.draw(graphics, this.width, this.height);
        }
        int x = panelX(), y = panelY();
        int rise = Math.round((1f - Ease.outCubic(shown)) * 12);
        Glass.pill(graphics, x, y + rise, PANEL_W, panelH(), Theme.PANEL, 16);
        BrandMark.draw(graphics, x + 12, y + 14 + rise, 22);
        graphics.text(this.font, "Space Client", x + 42, y + 16 + rise, Theme.TEXT, false);
        graphics.text(this.font, "Was möchtest du tun?", x + 42, y + 28 + rise, Theme.TEXT_DIM, false);
        String hint = "Esc schließt";
        graphics.text(this.font, hint, x + PANEL_W - 12 - this.font.width(hint), y + panelH() - 18 + rise, Theme.TEXT_DIM, false);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
