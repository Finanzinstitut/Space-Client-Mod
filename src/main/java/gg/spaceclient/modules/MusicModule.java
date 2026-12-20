package gg.spaceclient.modules;

import gg.spaceclient.module.HudModule;
import gg.spaceclient.music.Cover;
import gg.spaceclient.music.Lyrics;
import gg.spaceclient.music.MediaSession;
import gg.spaceclient.music.MusicWatcher;
import gg.spaceclient.music.NowPlaying;
import gg.spaceclient.setting.BooleanSetting;
import gg.spaceclient.setting.ColorSetting;
import gg.spaceclient.setting.IntSetting;
import gg.spaceclient.setting.ModeSetting;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.Arrays;

/**
 * Shows what the local Spotify or Amazon Music app is playing.
 *
 * The card takes the colours of the player it shows - Spotify black and
 * green, Amazon Music blue - with the album cover, a time bar and how long
 * the song has left.
 *
 * Only those two are read, on purpose: the track comes from the desktop app's
 * window title, so music playing in a browser has no process to read and is
 * ignored.
 *
 * Playback controls appear when the chat is open - see MusicControls, which
 * puts real buttons over this element while a screen has the mouse.
 */
public class MusicModule extends HudModule {

    private final ModeSetting source = new ModeSetting(
            "source", "Source", "Which player to read",
            Arrays.asList("BOTH", "SPOTIFY", "AMAZON"), "BOTH");

    private final BooleanSetting showSource = new BooleanSetting(
            "show_source", "Show player name", "Print which app the track came from", true);

    private final BooleanSetting hideWhenIdle = new BooleanSetting(
            "hide_when_idle", "Hide when nothing plays", "Draw nothing while paused", true);

    private final ColorSetting titleColor = new ColorSetting(
            "title_color", "Title colour", "Colour of the track name", 0xFFFFFFFF);

    private final ColorSetting artistColor = new ColorSetting(
            "artist_color", "Artist colour", "Colour of the artist line", 0xFF9A95C9);

    private final ModeSetting theme = new ModeSetting(
            "theme", "Colours",
            "PLAYER: Spotify green or Amazon Music blue, whichever is playing. "
                    + "CUSTOM: the colours below",
            Arrays.asList("PLAYER", "CUSTOM"), "PLAYER");

    private final ColorSetting accentColor = new ColorSetting(
            "accent_color", "Accent colour", "Bar and highlights, with custom colours", 0xFF7C5CFF);

    private final BooleanSetting showCover = new BooleanSetting(
            "show_cover", "Cover", "Show the album cover", true);

    private final BooleanSetting showProgress = new BooleanSetting(
            "show_progress", "Progress", "Show the time bar and how long is left", true);

    /**
     * Off by default, and that is the whole point of it being a setting: this
     * publishes what you are listening to, continuously, to anyone running the
     * client who can see you. That is a thing to opt into, not out of.
     */
    private final BooleanSetting overName = new BooleanSetting(
            "over_name", "Over name",
            "Show your track above your name tag to other Space Client players", false);

    /**
     * Starts the control host when the element is switched on.
     *
     * Starting it is the slow part, and the moment somebody presses play is
     * exactly when that is felt. Doing it here means the press is a line of
     * text down a pipe that is already open.
     */
    @Override
    protected void onEnable() {
        gg.spaceclient.music.MusicWatcher.warmControls();
    }

    public MusicModule() {
        // Top centre by default, where the players' own mini views sit
        super("music", "Now Playing", "Shows the track from Spotify or Amazon Music",
                0.34f, 0.02f, false);
        requires(gg.spaceclient.module.Access.VIP);
        addSettings(source, theme, showCover, showProgress, showSource, hideWhenIdle,
                overName, showOnSelf, lyrics, skyLyrics, skyFont, skyHeight, skySize, titleColor, artistColor, accentColor);
    }

    /**
     * Normally your own song is not drawn over your own head - it is already in
     * the HUD element, so it would just be there twice. This puts it there
     * anyway, which is the only way to check the whole chain without a second
     * account: the line you see has been to the worker and back.
     */
    private final BooleanSetting showOnSelf = new BooleanSetting(
            "over_name_self", "Over my own name",
            "Also draw your own track over your head, for testing", false);

    /** Whether your own track is drawn over your own head too. */
    public boolean showsOnSelf() {
        return showOnSelf.get();
    }

    /**
     * Off by default, and the description carries the warning rather than
     * burying it: the lyrics come from a community database, not from a
     * licensed source, and switching this on sends a line of someone else's
     * copyrighted words through the Space Client backend.
     */
    private final BooleanSetting lyrics = new BooleanSetting(
            "lyrics", "Lyrics",
            "Show the lyrics in their own bar under the card, the sung word rippling. Lyrics come from LRCLIB, "
                    + "a community database - they are not licensed, and enabling "
                    + "this shares one line with other players. Spotify only.", false);

    /**
     * The lyrics, and only the lyrics, large in the sky ahead of you - in
     * Inter Display, with the word being sung lit. Drawn by SkyLyrics.
     * Fetching them is the same lookup as above; nothing is shared for it.
     */
    private final BooleanSetting skyLyrics = new BooleanSetting(
            "sky_lyrics", "Lyrics in the sky",
            "Only the lyrics, large, floating in the sky ahead of you. Spotify only.", false);
    private final IntSetting skyHeight = new IntSetting(
            "sky_height", "Sky height (degrees)", "How far above the horizon the lyrics float", 28, 10, 70);
    private final ModeSetting skyFont = new ModeSetting(
            "sky_font", "Sky font",
            "SYSTEM: your computer's own (SF Pro on a Mac, Segoe UI on Windows). OWN_FILE: config/spaceclient/sky-font.ttf",
            gg.spaceclient.render.SkyFont.CHOICES, gg.spaceclient.render.SkyFont.SYSTEM);
    private final IntSetting skySize = new IntSetting(
            "sky_size", "Sky text size (percent)", "How large the lyrics are in the sky", 100, 40, 250);

    /** The line to put in the sky now, or NONE. */
    public Lyrics.Moment skyMoment() {
        if (!isEnabled() || !skyLyrics.get()) return Lyrics.Moment.NONE;
        NowPlaying playing = track();
        if (playing.isEmpty() || !playing.playing()) return Lyrics.Moment.NONE;
        double position = MediaSession.position();
        if (position < 0) return Lyrics.Moment.NONE;
        return Lyrics.moment(playing.artist(), playing.title(), position);
    }

    /** Which typeface the sky lyrics are set in (SkyFont). */
    public String skyFont() { return skyFont.get(); }

    /** Degrees above the horizon. */
    public int skyHeight() { return skyHeight.get(); }

    /** 1 is the default size. */
    public float skyScale() { return skySize.get() / 100f; }

    /** The colour the sung word is lit in, from the card's theme. */
    public int skyAccent() { return accentColor.get(); }

    /** Whether the current lyric line should be shown and shared. */
    public boolean showsLyrics() {
        return lyrics.get();
    }

    /** Whether the track is being published over the name tag. */
    public boolean sharesOverName() {
        return overName.get();
    }

    /** The track, after the source filter is applied. */
    public NowPlaying track() {
        NowPlaying playing = MusicWatcher.current();
        if (playing.isEmpty()) return playing;

        if (source.is("SPOTIFY") && !playing.source().equals("Spotify")) return NowPlaying.NOTHING;
        if (source.is("AMAZON") && !playing.source().equals("Amazon Music")) return NowPlaying.NOTHING;
        return playing;
    }

    public boolean shouldDraw() {
        return !(track().isEmpty() && hideWhenIdle.get());
    }

    @Override
    public void onTick() {
        MusicWatcher.tick();
    }

    @Override
    public int getWidth() { return WIDTH; }

    @Override
    public int getHeight() { return lyricBar() ? CARD_H + BAR_GAP + BAR_H : CARD_H; }

    /** Whether the lyric bar sits under the card right now. */
    private boolean lyricBar() {
        if (!lyrics.get()) return false;
        return !track().isEmpty() || editing();
    }

    private boolean editing() {
        return mc.gui != null
                && gg.spaceclient.compat.Screens.current() instanceof gg.spaceclient.ui.HudEditorScreen;
    }

    // ---------------- look ----------------

    /**
     * The colours of one player: plate, accent, title, subtitle, bar track.
     *
     * Both players get the same dark card; the accent is what tells them
     * apart - Spotify green, Amazon Music light blue - and it changes over by
     * itself when the music moves from one app to the other.
     */
    public record Palette(int plate, int accent, int title, int sub, int track) {}

    private static final Palette SPOTIFY =
            new Palette(0xD00E0F13, 0xFF1ED760, 0xFFFFFFFF, 0xFFA7A9B2, 0x40FFFFFF);
    private static final Palette AMAZON =
            new Palette(0xD00B121A, 0xFF4CC8F4, 0xFFFFFFFF, 0xFFA3BACB, 0x40BFE6FF);

    public Palette palette(NowPlaying playing) {
        if (theme.is("PLAYER") && !playing.isEmpty()) {
            return playing.source().equals("Spotify") ? SPOTIFY : AMAZON;
        }
        return new Palette(super.plateColour(), accentColor.get(),
                titleColor.get(), artistColor.get(), 0x40FFFFFF);
    }

    @Override
    protected int plateColour() {
        return palette(track()).plate();
    }

    // Layout, in the element's own units:
    //
    //   +--------+  Title                     |<  >  >|
    //   | cover  |  Artist
    //   |    ▮▮▮ |  ━━━━━━━━━━━━━━━━━──────────────
    //   +--------+  0:56                      -1:04
    //
    //   ( lyric line, the sung word rippling )        <- its own bar
    public static final int WIDTH = 214;
    private static final int CARD_H = 58;
    private static final int BAR_GAP = 4;
    private static final int BAR_H = 18;
    private static final int PAD = 8;
    private static final int COVER = CARD_H - PAD * 2;
    private static final int TEXT_X = PAD + COVER + 9;

    /** Size of one control button, and the gap between them. */
    public static final int CONTROL = 12;
    public static final int CONTROL_GAP = 3;

    /** Where the first control sits, from the element's corner. */
    public static int controlsX() { return WIDTH - PAD - (CONTROL * 3 + CONTROL_GAP * 2); }
    public static int controlsY() { return PAD; }

    /**
     * The card and, under it, the lyric bar - two plates, not one, so the
     * lyrics read as their own strip. Nothing at all while nothing plays when
     * that is what was asked for, except in the HUD editor.
     */
    @Override
    public void draw(GuiGraphicsExtractor graphics, int x, int y) {
        if (!shouldDraw() && !editing()) return;
        float scale = getScale();
        boolean scaled = scale != 1.0f && gg.spaceclient.ui.Scale.push(graphics, x, y, scale);
        int dx = scaled ? 0 : x;
        int dy = scaled ? 0 : y;
        try {
            NowPlaying playing = track();
            Palette colours = palette(playing);
            if (showsBackground()) {
                gg.spaceclient.ui.Glass.plate(graphics, dx, dy, WIDTH, CARD_H, colours.plate(), 14);
            }
            renderCard(graphics, dx, dy, playing, colours);
            if (lyricBar()) {
                int by = dy + CARD_H + BAR_GAP;
                if (showsBackground()) {
                    gg.spaceclient.ui.Glass.plate(graphics, dx, by, WIDTH, BAR_H, colours.plate(), BAR_H / 2);
                }
                renderLyrics(graphics, dx, by, playing, colours);
            }
        } finally {
            if (scaled) gg.spaceclient.ui.Scale.pop(graphics);
        }
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int x, int y) {
        // Drawn by draw(), which owns both plates
    }

    private void renderCard(GuiGraphicsExtractor graphics, int x, int y, NowPlaying playing, Palette colours) {
        boolean idle = playing.isEmpty();
        long now = System.currentTimeMillis();

        // Cover, or a record while there is none
        int cx = x + PAD, cy = y + PAD;
        Identifier cover = showCover.get() ? Cover.texture(playing) : null;
        boolean drewCover = cover != null
                && gg.spaceclient.ui.Textures.draw(graphics, cover, cx, cy, COVER, COVER);
        if (!drewCover) {
            gg.spaceclient.ui.Glass.flat(graphics, cx, cy, COVER, COVER, 0xFF1A1B22, 6);
            drawRecord(graphics, cx + (COVER - 30) / 2, cy + (COVER - 30) / 2, 30, colours.accent());
        }

        // A level meter in the cover's corner: moving while it plays, flat
        // while it is paused - the state without a word for it
        if (!idle) {
            int mx = cx + COVER - 15, my = cy + COVER - 12;
            gg.spaceclient.ui.Glass.flat(graphics, mx, my, 13, 10, 0xC0000000, 3);
            for (int b = 0; b < 3; b++) {
                float level = playing.playing()
                        ? 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(now / (150.0 + b * 37) + b * 1.9))
                        : 0.25f;
                int h = Math.max(1, Math.round(6 * level));
                int bx = mx + 2 + b * 4;
                graphics.fill(bx, my + 8 - h, bx + 2, my + 8, colours.accent());
            }
        }

        int textX = x + TEXT_X;
        int controlsLeft = x + controlsX();
        int titleRoom = controlsLeft - 6 - textX;

        String title = idle ? "Nothing playing" : playing.title();
        String subtitle = idle
                ? MusicWatcher.status()
                : playing.artist().isEmpty() ? playing.source() : playing.artist();

        graphics.text(mc.font,
                net.minecraft.network.chat.Component.literal(trimBold(title, titleRoom))
                        .withStyle(net.minecraft.ChatFormatting.BOLD),
                textX, y + PAD + 1, colours.title(), false);
        graphics.text(mc.font, trim(subtitle, titleRoom), textX, y + PAD + 12, colours.sub(), false);

        if (!idle) {
            int bx = x + controlsX(), by = y + controlsY();
            drawControl(graphics, bx, by, CONTROL, 0, playing.playing(), colours, false);
            drawControl(graphics, bx + CONTROL + CONTROL_GAP, by, CONTROL, 1, playing.playing(), colours, false);
            drawControl(graphics, bx + (CONTROL + CONTROL_GAP) * 2, by, CONTROL, 2, playing.playing(), colours, false);
        }

        double position = idle ? -1 : MediaSession.position();
        double duration = idle ? -1 : MediaSession.duration();
        int barX = textX, barW = x + WIDTH - PAD - textX, barY = y + CARD_H - PAD - 13;
        if (showProgress.get() && position >= 0 && duration > 0) {
            float done = (float) Math.min(1.0, position / duration);
            int filled = Math.round(barW * done);
            gg.spaceclient.ui.Glass.flat(graphics, barX, barY, barW, 3, colours.track(), 1);
            if (filled >= 2) gg.spaceclient.ui.Glass.flat(graphics, barX, barY, filled, 3, colours.accent(), 1);
            // The play head: a dot that sits on the bar
            int head = barX + Math.max(2, filled);
            gg.spaceclient.ui.Glass.flat(graphics, head - 3, barY - 2, 7, 7, 0xFFFFFFFF, 3);

            small(graphics, clock(position), barX, barY + 7, colours.sub());
            String left = "-" + clock(Math.max(0, duration - position));
            small(graphics, left, barX + barW - Math.round(mc.font.width(left) * SMALL), barY + 7, colours.sub());
            if (showSource.get()) {
                String from = playing.source();
                int fw = Math.round(mc.font.width(from) * SMALL);
                small(graphics, from, barX + (barW - fw) / 2, barY + 7, colours.accent());
            }
        } else if (!idle) {
            small(graphics, playing.playing() ? "Playing" : "Paused", barX, barY + 7, colours.sub());
        }
    }

    /**
     * The lyric bar: the line centred, the words already sung bright, those to
     * come dim, and the word being sung lit letter by letter - a wave runs
     * across it at the singer's pace, each letter lifting and taking the accent
     * as the wave passes.
     */
    private void renderLyrics(GuiGraphicsExtractor graphics, int x, int y, NowPlaying playing, Palette colours) {
        boolean idle = playing.isEmpty();
        Lyrics.Moment moment = Lyrics.Moment.NONE;
        if (!idle) {
            double position = MediaSession.position();
            if (position >= 0) moment = Lyrics.moment(playing.artist(), playing.title(), position);
        }

        int room = WIDTH - 20;
        int midY = y + (BAR_H - 8) / 2 + 1;
        if (moment.isEmpty()) {
            String why = idle ? "Lyrics appear here" : Lyrics.unavailable(playing.artist(), playing.title());
            if (why.isEmpty()) why = "\u266A";
            String shown = trim(why, (int) (room / SMALL));
            int w = Math.round(mc.font.width(shown) * SMALL);
            small(graphics, shown, x + (WIDTH - w) / 2, midY + 1, TO_COME);
            return;
        }

        String line = moment.text();
        float fit = Math.min(1f, room / (float) Math.max(1, mc.font.width(line)));
        float size = Math.max(0.62f, fit);
        if (mc.font.width(line) * size > room) {
            // Still too long at the smallest size: keep the sung word in view
            int keepFrom = Math.max(0, Math.min(moment.hasWord() ? moment.wordStart() - 12 : 0, line.length() - 1));
            line = (keepFrom > 0 ? "\u2026" : "") + line.substring(keepFrom);
            int shift = keepFrom > 0 ? keepFrom - 1 : 0;
            moment = new Lyrics.Moment(line, moment.wordStart() - shift, moment.wordEnd() - shift, moment.wordProgress());
            while (line.length() > 2 && mc.font.width(line) * size > room) line = line.substring(0, line.length() - 1);
        }

        float total = mc.font.width(line) * size;
        float cursor = x + (WIDTH - total) / 2f;
        float baseY = y + (BAR_H - 8 * size) / 2f;
        long now = System.currentTimeMillis();
        int ws = moment.hasWord() ? moment.wordStart() : -1;
        int we = moment.hasWord() ? moment.wordEnd() : -1;
        int letters = Math.max(1, we - ws);
        float wave = moment.wordProgress() * (letters + 1.5f) - 0.75f;   // where the crest is, in letters

        for (int i = 0; i < line.length(); i++) {
            String ch = String.valueOf(line.charAt(i));
            float lift = 0f;
            int colour;
            if (ws < 0) {
                colour = SUNG;
            } else if (i < ws) {
                colour = SUNG;
            } else if (i >= we) {
                colour = TO_COME;
            } else {
                float k = i - ws;
                float d = wave - k;                       // > 0: the wave has passed this letter
                float crest = (float) Math.exp(-(d * d) / 0.9f);
                lift = 2.2f * crest + 0.5f * (float) Math.sin(now / 140.0 + k * 0.9);
                float lit = Math.max(0f, Math.min(1f, d + 0.5f));
                colour = gg.spaceclient.ui.Ease.color(0xFFC9CAD2, colours.accent() | 0xFF000000, Math.max(lit, crest));
            }
            graphics.pose().pushMatrix();
            try {
                graphics.pose().translate(cursor, baseY - lift);
                graphics.pose().scale(size, size);
                graphics.text(mc.font, ch, 0, 0, colour, false);
            } finally {
                graphics.pose().popMatrix();
            }
            cursor += mc.font.width(ch) * size;
        }
    }

    /**
     * One round control button: 0 previous, 1 play or pause, 2 next.
     *
     * Public because the chat puts real, clickable buttons over these, and
     * they have to look exactly like what they cover.
     */
    public static void drawControl(GuiGraphicsExtractor graphics, int x, int y, int size,
                                   int kind, boolean playing, Palette colours, boolean hovered) {
        int base = kind == 1 ? 0xFFFFFFFF : (hovered ? 0x40FFFFFF : 0x00FFFFFF);
        if (kind == 1 && hovered) base = colours.accent();
        if (((base >>> 24) & 0xFF) > 0) gg.spaceclient.ui.Glass.flat(graphics, x, y, size, size, base, size / 2);

        int glyph = kind == 1 ? 0xFF0B0B0C : (hovered ? 0xFFFFFFFF : 0xFFD8D9E0);
        int inner = Math.max(5, size - 6);
        int gx = x + (size - inner) / 2;
        int gy = y + (size - inner) / 2;

        switch (kind) {
            case 0 -> {
                graphics.fill(gx, gy, gx + 1, gy + inner, glyph);
                triangle(graphics, gx + 1, gy, inner, false, glyph);
            }
            case 2 -> {
                triangle(graphics, gx, gy, inner, true, glyph);
                graphics.fill(gx + inner - 1, gy, gx + inner, gy + inner, glyph);
            }
            default -> {
                if (playing) {
                    int bar = Math.max(1, inner / 3);
                    graphics.fill(gx, gy, gx + bar, gy + inner, glyph);
                    graphics.fill(gx + inner - bar, gy, gx + inner, gy + inner, glyph);
                } else {
                    triangle(graphics, gx + 1, gy, inner, true, glyph);
                }
            }
        }
    }

    /** A solid triangle of the given height, pointing right or left. */
    private static void triangle(GuiGraphicsExtractor graphics, int x, int y, int height,
                                 boolean right, int colour) {
        int half = (height - 1) / 2;
        for (int row = 0; row < height; row++) {
            int w = half - Math.abs(row - half) + 1;
            if (right) graphics.fill(x, y + row, x + w, y + row + 1, colour);
            else graphics.fill(x + half + 1 - w, y + row, x + half + 1, y + row + 1, colour);
        }
    }

    /** Words already sung and the ones still to come. */
    private static final int SUNG = 0xFFF2F2F5;
    private static final int TO_COME = 0xFF7F8190;

    /** Minutes and seconds, the way every player shows them. */
    private static String clock(double seconds) {
        int total = (int) Math.floor(seconds);
        return (total / 60) + ":" + String.format("%02d", total % 60);
    }

    private static final float SMALL = 0.75f;

    /** Text at three quarters size, for the times and notes. */
    private void small(GuiGraphicsExtractor graphics, String text, int x, int y, int colour) {
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(x, y);
            graphics.pose().scale(SMALL, SMALL);
            graphics.text(mc.font, text, 0, 0, colour, false);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    /** Like trim, measured in bold, which is a pixel wider per character. */
    private String trimBold(String text, int room) {
        if (boldWidth(text) <= room) return text;
        while (text.length() > 1 && boldWidth(text + "..") > room) {
            text = text.substring(0, text.length() - 1);
        }
        return text + "..";
    }

    private int boldWidth(String text) {
        return mc.font.width(net.minecraft.network.chat.Component.literal(text)
                .withStyle(net.minecraft.ChatFormatting.BOLD));
    }

    /** A small record, drawn from rings so no texture has to load. */
    private void drawRecord(GuiGraphicsExtractor graphics, int x, int y, int size, int label) {
        int radius = size / 2;
        int cx = x + radius;
        int cy = y + radius;
        for (int row = 0; row < size; row++) {
            int dy = row - radius;
            double half = Math.sqrt(Math.max(0, radius * radius - dy * dy));
            if (half < 0.5) continue;
            int x1 = (int) Math.round(cx - half);
            int x2 = (int) Math.round(cx + half);
            graphics.fill(x1, y + row, x2, y + row + 1, 0xFF101016);
        }
        graphics.fill(cx - 4, cy - 4, cx + 4, cy + 4, label);
        graphics.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFF101016);
    }

    private String trim(String text, int room) {
        if (mc.font.width(text) <= room) return text;
        while (text.length() > 1 && mc.font.width(text + "..") > room) {
            text = text.substring(0, text.length() - 1);
        }
        return text + "..";
    }
}
