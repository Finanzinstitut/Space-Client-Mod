package gg.spaceclient.mixin;

import com.mojang.blaze3d.font.GlyphInfo;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * TrueType glyphs with half a GUI unit of shadow and bold offset instead of a
 * whole one. A whole unit is the pixel font's own step; under a smooth outline
 * it reads as the text drawn twice, which is what made shadowed and bold
 * Inter look smeared.
 */
@Mixin(targets = "com.mojang.blaze3d.font.TrueTypeGlyphProvider$Glyph")
public abstract class FontGlyphOffsetMixin {

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/font/GlyphInfo;simple(F)Lcom/mojang/blaze3d/font/GlyphInfo;"), require = 0)
    private GlyphInfo spaceclient$offsets(float exact, com.mojang.blaze3d.font.TrueTypeGlyphProvider provider,
                                          float left, float top, int width, int height, float pixels, int index) {
        // Letters step on in whole pixels of the size they were made for, so
        // each lands on the grid it was drawn on instead of between two
        float advance = exact > 0f && pixels > 0f ? Math.max(1, Math.round(pixels)) * exact / pixels : exact;
        return new GlyphInfo() {
            @Override public float getAdvance() { return advance; }
            @Override public float getBoldOffset() { return 0.5f; }
            @Override public float getShadowOffset() { return 0.5f; }
        };
    }
}
