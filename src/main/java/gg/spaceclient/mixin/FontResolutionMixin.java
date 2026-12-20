package gg.spaceclient.mixin;

import gg.spaceclient.font.FontPacks;

import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Space Client's own TrueType fonts drawn at the window's real resolution:
 * the outline is rasterised at exactly the pixels it will cover, the way a
 * browser does it, instead of at a fixed size that is then scaled up or down.
 */
@Mixin(TrueTypeGlyphProviderDefinition.class)
public abstract class FontResolutionMixin {

    @ModifyArg(method = "load", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/font/TrueTypeGlyphProvider;<init>(Ljava/nio/ByteBuffer;Lorg/lwjgl/util/freetype/FT_Face;FFFFLjava/lang/String;)V"),
            index = 3, require = 0)
    private float spaceclient$resolution(float oversample) {
        var location = ((TrueTypeGlyphProviderDefinition) (Object) this).location();
        if (!"spaceclient".equals(location.getNamespace())) return oversample;
        // 2.0 marks the menus' own font set (font/ui_*.json), anything else the game's
        return oversample == 2.0f ? FontPacks.menuRasterScale() : FontPacks.rasterScale();
    }
}
