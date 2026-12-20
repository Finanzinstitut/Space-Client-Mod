package gg.spaceclient.render;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.ui.Ease;
import gg.spaceclient.ui.Glass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * The client's notifications, top right: a friend request, a message, a
 * friend coming online, a request accepted, a new rank.
 *
 * Up to three stack under each other. Each slides in, carries a coloured
 * icon disc, a title and one line, and a thin bar along the bottom that runs
 * out with its time. Drawn above the HUD and the chat, never over a screen
 * that has the mouse - there it would sit on top of buttons.
 *
 * Every kind can be switched off on its own (see ClientSettings and the
 * Notifications screen).
 */
public final class Notifications {

    public enum Kind {
        REQUEST(0xFF6366F1, '+'),
        MESSAGE(0xFF0EA5E9, '"'),
        ONLINE(0xFF22C55E, '\u2022'),
        ACCEPTED(0xFFA855F7, '\u2713'),
        RANK(0xFFF59E0B, '\u2605'),
        EMOTE(0xFFEC4899, '*'),
        INFO(0xFF64748B, 'i');

        final int colour;
        final char glyph;

        Kind(int colour, char glyph) {
            this.colour = colour;
            this.glyph = glyph;
        }
    }

    private record Notice(Kind kind, String title, String line, int accent, long born) {}

    private static final List<Notice> shown = new ArrayList<>();

    private static final long LIFE_MS = 6000L;
    private static final int WIDTH = 190;
    private static final int HEIGHT = 36;
    private static final int GAP = 5;
    private static final int MARGIN = 8;
    private static final int MAX = 3;

    private Notifications() {}

    /** Adds one, unless its kind is switched off. Safe from any thread. */
    public static void show(Kind kind, String title, String line) {
        show(kind, title, line, kind.colour);
    }

    public static void show(Kind kind, String title, String line, int accent) {
        if (SpaceClient.getSettings() != null && !SpaceClient.getSettings().notifies(kind.name())) return;
        synchronized (shown) {
            // The same thing twice in a row is one notice, not two
            for (Notice n : shown) {
                if (n.kind == kind && n.title.equals(title) && n.line.equals(line)) return;
            }
            shown.add(new Notice(kind, title, line == null ? "" : line, accent, System.currentTimeMillis()));
            while (shown.size() > MAX) shown.remove(0);
        }
    }

    public static void draw(GuiGraphicsExtractor graphics, int width, int height) {
        List<Notice> now;
        synchronized (shown) {
            long t = System.currentTimeMillis();
            shown.removeIf(n -> t - n.born >= LIFE_MS);
            if (shown.isEmpty()) return;
            now = new ArrayList<>(shown);
        }

        var font = Minecraft.getInstance().font;
        int y = MARGIN;
        for (int i = now.size() - 1; i >= 0; i--) {
            Notice n = now.get(i);
            long age = System.currentTimeMillis() - n.born;
            float in = Ease.outCubic(Math.min(1f, age / 260f));
            float out = age > LIFE_MS - 400 ? (LIFE_MS - age) / 400f : 1f;
            float alpha = Math.max(0f, Math.min(in, out));
            if (alpha <= 0.01f) continue;
            int a = Math.round(255 * alpha);

            int x = width - WIDTH - MARGIN + Math.round((1f - in) * (WIDTH * 0.6f));

            Glass.plate(graphics, x, y, WIDTH, HEIGHT, fade(0xE6111219, a), 10);

            // Icon disc in the notice's colour
            int disc = 22;
            int dx = x + 8, dy = y + (HEIGHT - disc) / 2;
            Glass.flat(graphics, dx, dy, disc, disc, fade(n.accent, a), disc / 2);
            String glyph = String.valueOf(n.kind.glyph);
            graphics.text(font, glyph, dx + (disc - font.width(glyph)) / 2, dy + 7, fade(0xFFFFFFFF, a), false);

            int tx = dx + disc + 8;
            int room = x + WIDTH - 10 - tx;
            graphics.text(font, fit(font, n.title, room), tx, y + 8, fade(0xFFFFFFFF, a), false);
            if (!n.line.isEmpty()) {
                graphics.text(font, fit(font, n.line, room), tx, y + 20, fade(0xFFA9ABB8, a), false);
            }

            // Time left, as a bar that runs out
            float left = 1f - Math.min(1f, age / (float) LIFE_MS);
            int barW = Math.round((WIDTH - 20) * left);
            if (barW > 1) graphics.fill(x + 10, y + HEIGHT - 3, x + 10 + barW, y + HEIGHT - 2, fade(n.accent, a));

            y += HEIGHT + GAP;
        }
    }

    private static String fit(net.minecraft.client.gui.Font font, String text, int room) {
        if (font.width(text) <= room) return text;
        while (text.length() > 1 && font.width(text + "..") > room) text = text.substring(0, text.length() - 1);
        return text + "..";
    }

    private static int fade(int colour, int alpha) {
        int a = ((colour >>> 24) & 0xFF) * alpha / 255;
        return (a << 24) | (colour & 0xFFFFFF);
    }
}
