package gg.spaceclient.ui;

import gg.spaceclient.SpaceClient;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Liquid glass, drawn from a picture.
 *
 * Every rounded surface in the client - HUD plates, buttons, cards, the menu,
 * the Now Playing card - used to be built from rows of one-pixel fills. The
 * game places every GUI element by testing it against the others already on
 * screen (GuiRenderState.hasIntersection), so forty fills per button, times
 * two hundred item cells in the Drop Lock grid, was most of the frame.
 *
 * Here a shape is drawn once into a small image at the screen's own
 * resolution - a rounded rectangle with true anti-aliased corners, a soft
 * shadow, a sheen at the top and a bright rim where light catches the edge,
 * brightest at the top left and bottom right, the way glass refracts - and
 * then placed as nine pieces: four corners, four edges stretched along the
 * sides, and the middle stretched to fill. Nine draws for any size, and the
 * image depends only on the radius, the tint and the GUI scale, so a whole
 * menu shares a handful.
 */
public final class GlassTexture {

    /** What a surface looks like beyond its tint. */
    public enum Style {
        /** Lying on the world: a soft shadow around it. */
        FLOATING(5, 0.30f),
        /** Part of another surface: no shadow, just the edge. */
        FLAT(1, 0f);

        final int pad;
        final float shadow;

        Style(int pad, float shadow) {
            this.pad = pad;
            this.shadow = shadow;
        }
    }

    private record Key(int radius, int tint, Style style, int scale) {}

    private record Made(Identifier id, int unit, int scale, int size) {}

    private static final Map<Key, Made> MADE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Made> eldest) {
            if (size() <= 160) return false;
            Minecraft.getInstance().getTextureManager().release(eldest.getValue().id());
            return true;
        }
    };

    private static int serial = 0;
    private static boolean broken = false;

    private GlassTexture() {}

    /** Whether the pictures work here; false sends callers back to fills. */
    public static boolean available() {
        return !broken;
    }

    public static boolean draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                               int tint, int radius, Style style) {
        return draw(graphics, x, y, width, height, tint, radius, style,
                Glass.NO_CLIP_TOP, Glass.NO_CLIP_BOTTOM);
    }

    /**
     * Draws the surface; rows outside clipTop..clipBottom are left out, for
     * scrolling lists.
     *
     * @return false when no picture could be made, and the caller draws it
     *         the old way.
     */
    public static boolean draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                               int tint, int radius, Style style, int clipTop, int clipBottom) {
        if (broken || width <= 0 || height <= 0) return broken ? false : true;
        if (((tint >>> 24) & 0xFF) == 0) return true;
        int r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
        Made made = made(r, tint, style);
        if (made == null) return false;

        int pad = style.pad;
        int c = made.unit();            // corner piece, in GUI units: pad + r
        int s = made.scale();           // texels per GUI unit
        int tex = made.size();          // texture side, in texels

        int x0 = x - pad, y0 = y - pad;
        int x3 = x + width + pad, y3 = y + height + pad;
        int x1 = x0 + c, x2 = x3 - c;
        int y1 = y0 + c, y2 = y3 - c;
        if (x2 < x1) { int mid = (x0 + x3) / 2; x1 = mid; x2 = mid; }
        if (y2 < y1) { int mid = (y0 + y3) / 2; y1 = mid; y2 = mid; }

        // Columns and rows of the nine pieces: where they go and where they
        // come from in the picture (texels). The middle slice is one GUI unit
        // of picture, stretched.
        int[] dx = {x0, x1, x2, x3};
        int[] dy = {y0, y1, y2, y3};
        int[] su = {0, c * s, (c + 1) * s};
        int[] sw = {c * s, s, c * s};

        for (int row = 0; row < 3; row++) {
            int top = dy[row], bottom = dy[row + 1];
            int clippedTop = Math.max(top, clipTop), clippedBottom = Math.min(bottom, clipBottom);
            if (clippedBottom <= clippedTop) continue;
            float v = su[row];
            int vh = sw[row];
            if (row != 1) {
                // Corners and edges are drawn 1:1, so clipping moves into the picture
                v += (clippedTop - top) * s;
                vh = (clippedBottom - clippedTop) * s;
            }
            for (int col = 0; col < 3; col++) {
                int left = dx[col], right = dx[col + 1];
                if (right <= left) continue;
                graphics.blit(RenderPipelines.GUI_TEXTURED, made.id(),
                        left, clippedTop, (float) su[col], v,
                        right - left, clippedBottom - clippedTop,
                        sw[col], vh, tex, tex, 0xFFFFFFFF);
            }
        }
        return true;
    }

    private static int guiScale() {
        try {
            return Math.max(1, Math.min(6, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale())));
        } catch (Throwable t) {
            return 2;
        }
    }

    private static Made made(int radius, int tint, Style style) {
        int scale = guiScale();
        Key key = new Key(radius, tint, style, scale);
        Made known = MADE.get(key);
        if (known != null) return known;
        try {
            int unit = style.pad + radius;
            int size = (2 * unit + 1) * scale;
            NativeImage image = new NativeImage(size, size, true);
            paint(image, size, scale, style.pad, radius, tint, style);
            Identifier id = Identifier.fromNamespaceAndPath(SpaceClient.MOD_ID, "glass/" + (serial++));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
            Made made = new Made(id, unit, scale, size);
            MADE.put(key, made);
            return made;
        } catch (Throwable t) {
            broken = true;
            SpaceClient.LOGGER.warn("Glass surfaces fall back to fills: {}", t.toString());
            return null;
        }
    }

    /**
     * The picture: a rounded rectangle of side (2r+1) GUI units with `pad`
     * around it, sampled per texel against its signed distance.
     */
    private static void paint(NativeImage image, int size, int scale, int pad, int radius,
                              int tint, Style style) {
        float a = ((tint >>> 24) & 0xFF) / 255f;
        float tr = ((tint >> 16) & 0xFF) / 255f;
        float tg = ((tint >> 8) & 0xFF) / 255f;
        float tb = (tint & 0xFF) / 255f;

        // Everything in GUI units; one texel is 1/scale of one
        float half = radius + 0.5f;          // half the shape's side
        float centre = pad + half;
        float aa = 1f / scale;               // edge softness: one texel
        float rimWidth = 1.15f / scale + 0.35f;

        for (int py = 0; py < size; py++) {
            for (int px = 0; px < size; px++) {
                float ux = (px + 0.5f) / scale - centre;
                float uy = (py + 0.5f) / scale - centre;
                float d = roundedBox(ux, uy, half, radius);

                float cr = 0, cg = 0, cb = 0, ca = 0;

                // Shadow, outside the shape: a soft fall-off, heavier below
                if (style.shadow > 0f && d > -aa) {
                    float sd = roundedBox(ux, uy - 1.2f, half, radius);
                    float fall = Math.max(0f, 1f - Math.max(0f, sd) / (pad - 0.5f));
                    float sa = style.shadow * Math.min(1f, a + 0.25f) * fall * fall;
                    ca = sa;
                }

                // The body, anti-aliased at the edge
                float cover = clamp(0.5f - d / aa);
                if (cover > 0f) {
                    float ba = a * cover;
                    float rr = tr, gg = tg, bb = tb;

                    // Sheen: lighter toward the top, inside the top band only,
                    // so it survives the middle being stretched
                    float fromTop = uy + half;
                    if (fromTop < radius + 0.5f) {
                        float lift = 0.16f * (1f - fromTop / (radius + 0.5f));
                        rr += (1 - rr) * lift; gg += (1 - gg) * lift; bb += (1 - bb) * lift;
                    }

                    // The rim: a hairline just inside the edge, bright where
                    // the edge faces the light (top left) or its reflection
                    // (bottom right), faint on the sides
                    if (d > -rimWidth) {
                        float nx = roundedBox(ux + 0.25f, uy, half, radius) - roundedBox(ux - 0.25f, uy, half, radius);
                        float ny = roundedBox(ux, uy + 0.25f, half, radius) - roundedBox(ux, uy - 0.25f, half, radius);
                        float len = (float) Math.sqrt(nx * nx + ny * ny);
                        if (len > 0) { nx /= len; ny /= len; }
                        float facing = -(nx * -0.55f + ny * -0.83f);   // light from the top left
                        float bright = Math.abs(facing);
                        float rim = (0.10f + 0.42f * bright * bright) * (1f - Math.max(0f, -d) / rimWidth);
                        rr += (1 - rr) * rim; gg += (1 - gg) * rim; bb += (1 - bb) * rim;
                        ba = Math.max(ba, Math.min(1f, a + rim * 0.9f) * cover);
                    }

                    // Composite body over shadow
                    float oa = ba + ca * (1 - ba);
                    if (oa > 0) {
                        cr = (rr * ba + cr * ca * (1 - ba)) / oa;
                        cg = (gg * ba + cg * ca * (1 - ba)) / oa;
                        cb = (bb * ba + cb * ca * (1 - ba)) / oa;
                    }
                    ca = oa;
                }

                int argb = (Math.round(clamp(ca) * 255) << 24)
                        | (Math.round(clamp(cr) * 255) << 16)
                        | (Math.round(clamp(cg) * 255) << 8)
                        | Math.round(clamp(cb) * 255);
                image.setPixel(px, py, argb);
            }
        }
    }

    /** Signed distance to a square of half-side `half` with corners of radius r. */
    private static float roundedBox(float x, float y, float half, float r) {
        float qx = Math.abs(x) - (half - r);
        float qy = Math.abs(y) - (half - r);
        float ox = Math.max(qx, 0f), oy = Math.max(qy, 0f);
        return (float) Math.sqrt(ox * ox + oy * oy) + Math.min(Math.max(qx, qy), 0f) - r;
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
