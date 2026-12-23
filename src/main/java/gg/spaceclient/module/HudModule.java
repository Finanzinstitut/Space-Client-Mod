package gg.spaceclient.module;

import com.google.gson.JsonObject;
import gg.spaceclient.setting.BooleanSetting;
import gg.spaceclient.setting.ColorSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A module that draws on the HUD. Position is a fraction of the screen so
 * elements keep their place when the window is resized.
 */
public abstract class HudModule extends Module {
    private float xPercent;
    private float yPercent;

    /**
     * How large this element draws, 1 being its natural size.
     *
     * Per element rather than one setting for the whole HUD, because the
     * elements are read at different distances of attention: a coordinate
     * readout is glanced at and wants to be small, a follower count during a
     * stream is being shown to other people and wants to be large.
     */
    private float scale = 1.0f;

    public static final float MIN_SCALE = 0.5f;
    public static final float MAX_SCALE = 3.0f;

    /**
     * HUD elements get their own look, separate from the menu: a plain grey
     * plate behind the content so the readout stays legible over any terrain.
     */
    private final BooleanSetting background = new BooleanSetting(
            "background", "Background", "Draw a glass plate behind this element", true);

    /**
     * The plate this class shipped with before the glass look: mid grey at
     * half opacity, which is the Minecraft way of drawing a box.
     */
    private static final int LEGACY_PLATE = 0x80404040;

    /** Near black and mostly opaque, which is what reads as glass on any world. */
    private static final int GLASS_PLATE = 0xA810101A;

    /** The plate of 1.65 and before: darker and nearly opaque, before liquid glass. */
    private static final int DARK_PLATE = 0xE60E0E14;

    private final ColorSetting backgroundColor = new ColorSetting(
            "background_color", "Background colour", "Colour of the plate", GLASS_PLATE);

    /**
     * The colour to draw the plate in.
     *
     * Somebody who never touched the setting should get the new look rather
     * than the old grey carried forward out of their config file. An exact
     * match on the old default is as close to "never touched" as this can get;
     * anybody who deliberately picked that exact grey can pick it again.
     */
    /**
     * The plate colour this frame. An element that themes itself - the music
     * card takes the colours of the player it shows - overrides this; every
     * other element gets the setting.
     */
    /** Whether the player wants a plate behind this element. */
    protected boolean showsBackground() { return background.get(); }

    protected int plateColour() { return plateTint(); }

    /** How round the plate's corners are; a card-shaped element wants less. */
    protected int plateRadius(int plateHeight) { return Math.min(12, plateHeight / 2); }

    protected int plateTint() {
        int stored = backgroundColor.get();
        // An untouched plate of an older version takes today's glass
        return stored == LEGACY_PLATE || stored == DARK_PLATE ? GLASS_PLATE : stored;
    }

    protected HudModule(String id, String name, String description,
                        float defaultX, float defaultY, boolean enabledByDefault) {
        super(id, name, description, enabledByDefault);
        this.xPercent = defaultX;
        this.yPercent = defaultY;
        addSettings(background, backgroundColor);
    }

    /** Lets a module opt out of the plate when it draws its own. */
    protected void setBackgroundEnabled(boolean enabled) {
        background.set(enabled);
    }

    /** Width and height of the drawn content, used to size the plate. */
    public abstract int getWidth();
    public abstract int getHeight();

    /**
     * How often this element's text is allowed to be rebuilt, in milliseconds.
     *
     * Overridden by anything that genuinely has to keep up with the frame rate.
     * Everything else is read by a human eye, and a human eye cannot tell four
     * hundred updates a second from ten.
     */
    protected long refreshMillis() { return 100; }

    private String cachedText = null;
    private boolean usesCachedText = false;
    private long cachedAt = 0L;

    /**
     * The element's text, rebuilt at most once per refresh window.
     *
     * The HUD loop asks every module for its width and then draws it, so any
     * text built inside those methods is built twice a frame. Twenty modules
     * formatting strings four hundred times a second is real work and real
     * garbage, and it is the reason a HUD can cost frames rather than just
     * occupy pixels. The supplier runs on the tick that needs it and the answer
     * is handed out until it goes stale.
     */
    protected String cachedText(java.util.function.Supplier<String> builder) {
        usesCachedText = true;
        long now = System.currentTimeMillis();
        if (cachedText == null || now - cachedAt >= refreshMillis()) {
            cachedText = builder.get();
            cachedLines = null;
            cachedAt = now;
        }
        return cachedText;
    }

    private String[] cachedLines = null;

    /**
     * The same text, already split into lines.
     *
     * Worth its own cache because caching the string alone did not finish the
     * job. A multi line element calls split in getWidth, again in getHeight and
     * a third time while drawing - three arrays per module per frame, for a
     * string that had not changed since the last refresh. With forty modules
     * on screen that is a steady stream of garbage produced by the very client
     * that also ships an FPS module, which is not a good look.
     *
     * Split once when the text is rebuilt, handed out until then.
     */
    protected String[] cachedLines(java.util.function.Supplier<String> builder) {
        String text = cachedText(builder);
        if (cachedLines == null) {
            cachedLines = text.isEmpty() ? EMPTY_LINES : text.split("\n");
        }
        return cachedLines;
    }

    private static final String[] EMPTY_LINES = new String[0];

    /** Drops the cache, for when a setting changes what the text should say. */
    protected void invalidateText() {
        cachedText = null;
        cachedLines = null;
        sized = false;
    }

    /**
     * Whether there is anything to show right now. An element with nothing to
     * say draws nothing at all: an empty plate reads as something broken. The
     * editor shows it regardless, or it could not be placed.
     */
    protected boolean hasContent() { return true; }

    private static boolean inEditor() {
        return gg.spaceclient.compat.Screens.current() instanceof gg.spaceclient.ui.HudEditorScreen;
    }

    /**
     * Draws the plate, then the element itself. Subclasses implement render();
     * this is what the HUD loop calls.
     */
    public void draw(GuiGraphicsExtractor graphics, int x, int y) {
        if (!hasContent() && !inEditor()) return;
        // When scaling works the matrix has already moved to the element's
        // corner, so everything below draws from the origin instead
        boolean scaled = scale != 1.0f && gg.spaceclient.ui.Scale.push(graphics, x, y, scale);
        int drawX = scaled ? 0 : x;
        int drawY = scaled ? 0 : y;

        try {
            if (background.get()) {
                // A glass pill rather than a grey box. Rounded off a circle, so
                // a short element comes out as a capsule and a tall one keeps a
                // sane corner; darker and more opaque than the old plate, with
                // the edge falling off into the world instead of stopping dead.
                // Tight to the text: stacked elements sit a line apart, and a
                // plate taller than that put every one on top of the next
                int padX = 4, padY = 2;
                int plateW = measuredWidth() + padX * 2;
                int plateH = measuredHeight() + padY * 2;

                gg.spaceclient.ui.Glass.plate(graphics,
                        drawX - padX, drawY - padY, plateW, plateH,
                        plateColour(), plateRadius(plateH));
            }
            render(graphics, drawX, drawY);
        } finally {
            // In a finally block because a module that throws mid-draw would
            // otherwise leave the matrix pushed and skew everything drawn after
            // it for the rest of the frame
            if (scaled) gg.spaceclient.ui.Scale.pop(graphics);
        }
    }

    /**
     * Whether the editor refuses to move or resize this element.
     *
     * Exists because of what the HUD is for: once something sits exactly where
     * you want it, the next visit to the editor is about a different element,
     * and nudging the settled one by two pixels on the way past is the most
     * annoying thing the editor can do.
     */
    private boolean locked = false;

    public boolean isLocked() { return locked; }
    public void setLocked(boolean value) { this.locked = value; }

    public float getScale() { return scale; }

    public void setScale(float value) {
        // Not finite means a corrupt config, and clamping does not catch it:
        // Math.min and Math.max hand NaN straight back, so a NaN would sail
        // through the bounds and end up as the scale. From there the element
        // draws nowhere and cannot be dragged back, because the editor needs a
        // position to grab and there isn't one.
        if (!Float.isFinite(value)) return;
        this.scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, value));
    }

    /**
     * The size this element occupies on screen.
     *
     * getWidth and getHeight are the content's own measurements and stay
     * unscaled, because the module draws in its own coordinates. Anything
     * asking where the element *is* - the editor's outline, its grab area -
     * wants these instead.
     */
    public int getScaledWidth() { return Math.round(measuredWidth() * scale); }
    public int getScaledHeight() { return Math.round(measuredHeight() * scale); }

    /**
     * getWidth and getHeight, measured once a frame.
     *
     * Every frame asks each element for its size several times - for its
     * position, for its plate, for the editor - and measuring means laying
     * the text out, bidi reordering and all. The profiler had that at more
     * than a quarter of what the HUD cost. The size is held for a few frames,
     * and measured again at once when the text is due to be rebuilt, so the
     * plate and the text on it always change together.
     */
    private int sizeWidth, sizeHeight;
    private long sizedAt = 0L;
    private boolean sized = false;

    private void measure() {
        long now = System.nanoTime();
        boolean textDue = cachedText == null || System.currentTimeMillis() - cachedAt >= refreshMillis();
        if (sized && now - sizedAt < (usesCachedText && !textDue ? TEXT_HOLD_NANOS : SIZE_HOLD_NANOS)) return;
        sized = true;
        sizeWidth = getWidth();
        sizeHeight = getHeight();
        sizedAt = now;
    }

    private static final long SIZE_HOLD_NANOS = 4_000_000L;
    private static final long TEXT_HOLD_NANOS = 100_000_000L;

    protected int measuredWidth() { measure(); return sizeWidth; }
    protected int measuredHeight() { measure(); return sizeHeight; }

    public void setPosition(float x, float y) {
        // Same reasoning as setScale: a non finite value survives the clamp
        // and puts the element somewhere it can never be recovered from
        if (Float.isFinite(x)) this.xPercent = Math.max(0f, Math.min(1f, x));
        if (Float.isFinite(y)) this.yPercent = Math.max(0f, Math.min(1f, y));
    }

    /** The stored fractions, for anything saving a layout of its own. */
    public float getXPercent() { return xPercent; }
    public float getYPercent() { return yPercent; }

    /**
     * Where the element's corner goes, kept on screen.
     *
     * The position is a fraction of the screen, but an element can grow after
     * it was placed - the effects list gains a line, a name gets longer - and
     * one placed near the right edge then ran off it. It is pulled back in by
     * however much it would overhang.
     */
    public int getX(int screenWidth) {
        int x = (int) (xPercent * screenWidth);
        return Math.max(0, Math.min(x, screenWidth - getScaledWidth()));
    }

    public int getY(int screenHeight) {
        int y = (int) (yPercent * screenHeight);
        return Math.max(0, Math.min(y, screenHeight - getScaledHeight()));
    }

    public abstract void render(GuiGraphicsExtractor graphics, int x, int y);

    @Override
    public void save(JsonObject json) {
        super.save(json);
        json.addProperty("x", xPercent);
        json.addProperty("y", yPercent);
        json.addProperty("scale", scale);
        json.addProperty("locked", locked);
    }

    @Override
    public void load(JsonObject json) {
        super.load(json);
        if (json.has("x")) xPercent = json.get("x").getAsFloat();
        if (json.has("y")) yPercent = json.get("y").getAsFloat();
        if (json.has("scale")) setScale(json.get("scale").getAsFloat());
        if (json.has("locked")) locked = json.get("locked").getAsBoolean();
    }
}
