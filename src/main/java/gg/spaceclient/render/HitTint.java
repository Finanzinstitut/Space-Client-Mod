package gg.spaceclient.render;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.access.TintHolder;
import gg.spaceclient.modules.HitColorModule;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
//#if MC < 26.4
import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Field;

/**
 * Paints the hit colours into the game's entity overlay texture.
 *
 * That texture is 16 by 16. Its top eight rows are the red hurt flash, its
 * bottom eight the white creeper swell, and the game only ever samples rows 3
 * and 10. Rows 1 and 6 are therefore free: the hit colour goes into one, the
 * reach colour into the other, and a model pointed at either is shaded with it
 * exactly like the red flash shades it - across the skin, not around it.
 *
 * The shader keeps overlay alpha worth of the model's own colour, so the
 * setting's alpha (how strong the tint is) is written inverted.
 */
public final class HitTint {
    private static final int SIZE = 16;
    private static final int HIT_ROW = 1;
    private static final int REACH_ROW = 6;

    private static Field textureField;
    private static Object painted;
    private static int paintedHit;
    private static int paintedReach;

    private static boolean ready = false;
    private static boolean failed = false;
    private static String failure = "";

    private HitTint() {}

    /** For diagnostics: whether the colours made it into the texture. */
    public static String status() {
        if (failed) return "failed: " + failure;
        return ready ? "ok" : "not used yet";
    }

    /**
     * What an entity should be drawn with this frame.
     * Called during extraction, on the render thread.
     */
    public static int decide(Entity entity, boolean hurt) {
        if (failed) return TintHolder.NONE;

        var manager = SpaceClient.getModuleManager();
        if (manager == null) return TintHolder.NONE;
        if (!(manager.get("hitcolor") instanceof HitColorModule module)) return TintHolder.NONE;

        int kind = module.kindFor(entity, hurt);
        if (kind == TintHolder.NONE) return kind;

        // Only hand out a row once it actually holds the colour; until then the
        // entity keeps the game's own look rather than whatever the row had
        return paint(module.hitColour(), module.reachColour()) ? kind : TintHolder.NONE;
    }

    /** The game's overlay coordinates with the row swapped for ours. */
    public static int overlayFor(int tint, int original) {
        if (!ready) return original;
        int row = tint == TintHolder.HIT ? HIT_ROW : REACH_ROW;
        // Column (the creeper swell) kept, row replaced: pack is u | v << 16
        return (original & 0xFFFF) | (row << 16);
    }

    //#if MC >= 26.4
    //$$ private static com.mojang.renderpearl.api.textures.GpuTexture ownTexture;
    //$$ private static NativeImage ownPixels;
    //$$ private static Object swappedFor;
    //$$
    //$$ /**
    //$$  * Writes the colours into the texture if they are not there already.
    //$$  * 26.4 keeps only a view of a texture that is closed after its one upload,
    //$$  * so the overlay gets a texture of ours, with the game's pixels plus our rows.
    //$$  */
    //$$ private static boolean paint(int hit, int reach) {
    //$$     try {
    //$$         OverlayTexture overlay = Minecraft.getInstance().gameRenderer.overlayTexture();
    //$$         if (overlay == null) return fail("overlay texture not found");
    //$$         if (overlay == painted && hit == paintedHit && reach == paintedReach) return true;
    //$$         if (Minecraft.getInstance().getWindow().isIconified()) return ready;
    //$$
    //$$         var device = com.mojang.blaze3d.systems.RenderSystem.getDevice();
    //$$         if (swappedFor != overlay) {
    //$$             if (textureField == null) {
    //$$                 for (Field field : OverlayTexture.class.getDeclaredFields()) {
    //$$                     if (com.mojang.renderpearl.api.textures.GpuTextureView.class.isAssignableFrom(field.getType())) {
    //$$                         field.setAccessible(true);
    //$$                         textureField = field;
    //$$                         break;
    //$$                     }
    //$$                 }
    //$$                 if (textureField == null) return fail("overlay texture not found");
    //$$             }
    //$$             if (ownTexture == null) {
    //$$                 ownTexture = device.createTexture(() -> "Space Client hit colours",
    //$$                         com.mojang.renderpearl.api.textures.GpuTexture.USAGE_COPY_DST
    //$$                                 | com.mojang.renderpearl.api.textures.GpuTexture.USAGE_TEXTURE_BINDING,
    //$$                         com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM, SIZE, SIZE, 1, 1);
    //$$                 ownPixels = new NativeImage(SIZE, SIZE, false);
    //$$                 for (int y = 0; y < SIZE; y++) {
    //$$                     for (int x = 0; x < SIZE; x++) {
    //$$                         // The game's own content, as OverlayTexture makes it
    //$$                         ownPixels.setPixel(x, y, y < 8 ? 0xB2FF0000
    //$$                                 : net.minecraft.util.ARGB.white((int) ((1.0F - x / 15.0F * 0.75F) * 255.0F)));
    //$$                     }
    //$$                 }
    //$$             }
    //$$             textureField.set(overlay, device.createTextureView(ownTexture));
    //$$             swappedFor = overlay;
    //$$         }
    //$$
    //$$         int hitPixel = toOverlay(hit);
    //$$         int reachPixel = toOverlay(reach);
    //$$         for (int x = 0; x < SIZE; x++) {
    //$$             ownPixels.setPixel(x, HIT_ROW, hitPixel);
    //$$             ownPixels.setPixel(x, REACH_ROW, reachPixel);
    //$$         }
    //$$         ownPixels.writeToGpuTexture(device.createCommandEncoder(), ownTexture);
    //$$
    //$$         painted = overlay;
    //$$         paintedHit = hit;
    //$$         paintedReach = reach;
    //$$         ready = true;
    //$$         return true;
    //$$     } catch (Throwable t) {
    //$$         return fail(t.getClass().getSimpleName() + ": " + t.getMessage());
    //$$     }
    //$$ }
    //#else
    /** Writes the colours into the texture if they are not there already. */
    private static boolean paint(int hit, int reach) {
        try {
            OverlayTexture overlay = Minecraft.getInstance().gameRenderer.overlayTexture();
            DynamicTexture texture = texture(overlay);
            if (texture == null) return fail("overlay texture not found");

            if (texture == painted && hit == paintedHit && reach == paintedReach) return true;

            // No uploads to the card while minimised; the old colours stay
            // until the window is back, which is the next time anyone sees them
            if (Minecraft.getInstance().getWindow().isIconified()) return ready;

            NativeImage pixels = texture.getPixels();
            if (pixels == null) return fail("overlay texture has no pixels");

            int hitPixel = toOverlay(hit);
            int reachPixel = toOverlay(reach);
            for (int x = 0; x < SIZE; x++) {
                pixels.setPixel(x, HIT_ROW, hitPixel);
                pixels.setPixel(x, REACH_ROW, reachPixel);
            }
            texture.upload();

            painted = texture;
            paintedHit = hit;
            paintedReach = reach;
            ready = true;
            return true;
        } catch (Throwable t) {
            return fail(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }
    //#endif

    /**
     * A setting colour as an overlay pixel.
     * The setting's alpha is how much colour; the overlay's is how much model.
     */
    static int toOverlay(int argb) {
        int strength = (argb >>> 24) & 0xFF;
        return ((255 - strength) << 24) | (argb & 0x00FFFFFF);
    }

    //#if MC < 26.4
    private static DynamicTexture texture(OverlayTexture overlay) throws IllegalAccessException {
        if (overlay == null) return null;
        if (textureField == null) {
            for (Field field : OverlayTexture.class.getDeclaredFields()) {
                if (DynamicTexture.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    textureField = field;
                    break;
                }
            }
            if (textureField == null) return null;
        }
        return (DynamicTexture) textureField.get(overlay);
    }
    //#endif

    private static boolean fail(String why) {
        // Once is enough: every entity would otherwise retry it every frame
        failed = true;
        ready = false;
        failure = why;
        SpaceClient.LOGGER.warn("Hit colour disabled, the game's red flash stays: {}", why);
        return false;
    }
}
