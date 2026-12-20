package gg.spaceclient.ui;

import gg.spaceclient.emote.EmoteDef;
import gg.spaceclient.emote.Emotes;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The emote wheel: eight emotes round a circle, the one under the pointer
 * lit, a click plays it. More than eight turn into pages (the arrows, or the
 * mouse wheel). The world stays visible behind it.
 */
public class EmoteWheelScreen extends Screen {

    private static final int PER_PAGE = 8;
    private static final int RADIUS = 92;
    private static final int SLOT = 46;

    private int page = 0;
    private final long openedAt = System.currentTimeMillis();

    public EmoteWheelScreen() {
        super(Component.literal("Emotes"));
    }

    private List<EmoteDef> emotes() { return Emotes.list(); }

    private int pages() { return Math.max(1, (emotes().size() + PER_PAGE - 1) / PER_PAGE); }

    private int cx() { return this.width / 2; }
    private int cy() { return this.height / 2; }

    /** Slot index under the pointer on this page, or -1. */
    private int slotAt(double mx, double my) {
        double dx = mx - cx(), dy = my - cy();
        double dist = Math.sqrt(dx * dx + dy * dy);
        if (dist < 34 || dist > RADIUS + SLOT) return -1;
        double angle = Math.atan2(dy, dx) + Math.PI / 2 + Math.PI / PER_PAGE;
        if (angle < 0) angle += Math.PI * 2;
        int slot = (int) (angle / (Math.PI * 2 / PER_PAGE)) % PER_PAGE;
        int index = page * PER_PAGE + slot;
        return index < emotes().size() ? slot : -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        keys();
        graphics.fill(0, 0, this.width, this.height, 0x66000000);
        float in = Ease.outCubic(Math.min(1f, (System.currentTimeMillis() - openedAt) / 180f));
        int radius = Math.round(RADIUS * (0.8f + 0.2f * in));

        List<EmoteDef> list = emotes();
        int hovered = slotAt(mouseX, mouseY);

        // The ring the slots sit on
        Glass.pill(graphics, cx() - radius - SLOT / 2 - 8, cy() - radius - SLOT / 2 - 8,
                (radius + SLOT / 2 + 8) * 2, (radius + SLOT / 2 + 8) * 2, 0xB0111219, radius + SLOT / 2 + 8);

        for (int slot = 0; slot < PER_PAGE; slot++) {
            int index = page * PER_PAGE + slot;
            double angle = -Math.PI / 2 + slot * (Math.PI * 2 / PER_PAGE);
            int sx = cx() + (int) Math.round(Math.cos(angle) * radius) - SLOT / 2;
            int sy = cy() + (int) Math.round(Math.sin(angle) * radius) - SLOT / 2;
            boolean lit = slot == hovered;
            if (index >= list.size()) {
                Glass.flat(graphics, sx + 8, sy + 8, SLOT - 16, SLOT - 16, 0x22FFFFFF, (SLOT - 16) / 2);
                continue;
            }
            EmoteDef def = list.get(index);
            int grow = lit ? 3 : 0;
            Glass.flat(graphics, sx - grow, sy - grow, SLOT + grow * 2, SLOT + grow * 2,
                    lit ? Theme.accent() : 0xFF22232E, (SLOT + grow * 2) / 2);
            String label = ToggleRow.fit(this.font, def.name, SLOT + 10);
            graphics.text(this.font, label, sx + (SLOT - this.font.width(label)) / 2, sy + SLOT / 2 - 4,
                    0xFFFFFFFF, false);
            String number = String.valueOf(slot + 1);
            graphics.text(this.font, number, sx + (SLOT - this.font.width(number)) / 2, sy + SLOT - 11,
                    lit ? 0xFFE0E7FF : 0xFF6B6F82, false);
        }

        // The middle: what a click does
        Glass.flat(graphics, cx() - 34, cy() - 34, 68, 68, 0xFF17181F, 34);
        String title = hovered >= 0 ? list.get(page * PER_PAGE + hovered).name
                : Emotes.playing() ? Emotes.playingName() : "Emotes";
        graphics.text(this.font, ToggleRow.fit(this.font, title, 62), cx() - Math.min(62, this.font.width(title)) / 2,
                cy() - 9, 0xFFFFFFFF, false);
        String hint = hovered >= 0 ? "Klick" : Emotes.playing() ? "Stopp: Leertaste" : "wählen";
        graphics.text(this.font, hint, cx() - this.font.width(hint) / 2, cy() + 3, 0xFF8D91A6, false);

        // Pages and where your own emotes go
        int bottom = cy() + radius + SLOT / 2 + 20;
        if (pages() > 1) {
            String pageText = "\u2039  Seite " + (page + 1) + " / " + pages() + "  \u203A";
            graphics.text(this.font, pageText, cx() - this.font.width(pageText) / 2, bottom, 0xFFE5E7EF, false);
            bottom += 12;
        }
        String foot = "Taste 1-8 oder Klick \u00B7 Mausrad: Seite \u00B7 Eigene Emotes: config/spaceclient/emotes";
        graphics.text(this.font, foot, cx() - this.font.width(foot) / 2, bottom, 0xFF8D91A6, false);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int slot = slotAt(event.x(), event.y());
        if (slot >= 0) {
            pick(slot);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void pick(int slot) {
        int index = page * PER_PAGE + slot;
        List<EmoteDef> list = emotes();
        if (index >= list.size()) return;
        gg.spaceclient.compat.Screens.set(null);
        Emotes.play(list.get(index).id);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return turn(scrollY);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return turn(amount);
    }

    private boolean turn(double amount) {
        if (pages() <= 1 || amount == 0) return false;
        page = Math.floorMod(page + (amount < 0 ? 1 : -1), pages());
        return true;
    }

    /**
     * Keys by polling, as the rest of the client does: the key event API is
     * not the same on every game version this builds for. A key counts once,
     * and only after the keyboard was seen without it (the B that opened the
     * wheel must not pick anything).
     */
    private final boolean[] held = new boolean[400];
    private boolean armed = false;

    private boolean pressed(int key) {
        boolean down = gg.spaceclient.input.RawKeyboard.isDown(key);
        boolean was = held[key];
        held[key] = down;
        return armed && down && !was;
    }

    private void keys() {
        boolean any = false;
        for (int k : new int[]{49, 50, 51, 52, 53, 54, 55, 56, 32, 262, 263}) {
            if (pressed(k)) {
                if (k >= 49 && k <= 56) { pick(k - 49); return; }
                if (k == 32) { Emotes.stop(); onClose(); return; }
                if (k == 262) turn(-1);
                if (k == 263) turn(1);
            }
            any |= held[k];
        }
        if (!any) armed = true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
