package gg.spaceclient.mixin;

import gg.spaceclient.font.FontPacks;

import net.minecraft.client.gui.font.FontTexture;

//#if MC >= 26.3
import com.mojang.renderpearl.api.textures.FilterMode;
//#else
//$$ import com.mojang.blaze3d.textures.FilterMode;
//#endif

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Glyph sheets sampled smoothly while a TrueType font (Inter, Open Sans) is
 * on. The game samples them pixel for pixel, which keeps its own bitmap font
 * crisp but turns an outline font drawn at any other scale into stair steps.
 */
@Mixin(FontTexture.class)
public abstract class FontSmoothMixin {

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/SamplerCache;getRepeat"), require = 0)
    private FilterMode spaceclient$smooth(FilterMode mode) {
        return FontPacks.smoothText() ? FilterMode.LINEAR : mode;
    }
}
