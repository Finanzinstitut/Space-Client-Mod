package gg.spaceclient.compat;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
//#if MC >= 26.4
//$$ import java.util.HashMap;
//$$ import java.util.Map;
//$$ import net.minecraft.client.renderer.texture.ExternalTextureProvider;
//$$ import net.minecraft.client.renderer.texture.TextureResources;
//#else
import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif

/**
 * Puts an image into the texture manager under an identifier, and takes it
 * out again. 26.4 replaced DynamicTexture with texture providers, which do
 * not own what they hand out, so the GPU texture is kept and closed here.
 */
public final class Tex {
    //#if MC >= 26.4
    //$$ private static final Map<Identifier, TextureResources> OWNED = new HashMap<>();
    //#endif

    private Tex() {}

    /** Registers the image; the texture manager (or this class) owns it afterwards. */
    public static void register(Identifier id, NativeImage image) {
        //#if MC >= 26.4
        //$$ TextureResources texture;
        //$$ try (image) {
        //$$     texture = TextureResources.from2dImage(id::toString, image);
        //$$ }
        //$$ Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
        //$$ TextureResources old = OWNED.put(id, texture);
        //$$ if (old != null) old.close();
        //#else
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        //#endif
    }

    /** Drops the texture registered under the identifier, if any. */
    public static void release(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
        //#if MC >= 26.4
        //$$ TextureResources old = OWNED.remove(id);
        //$$ if (old != null) old.close();
        //#endif
    }
}
