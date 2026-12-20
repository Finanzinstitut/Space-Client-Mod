package gg.spaceclient.mixin;

import gg.spaceclient.font.FontPacks;
import gg.spaceclient.ui.UiScale;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FontDescription;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * While a Space Client screen is being drawn at its own scale, its plain text
 * comes from the menu font set: the same face with glyphs rasterised at that
 * scale. One set of glyphs cannot be sharp at two sizes; scaling the game's
 * down to the menu's was what made the menus' text look ragged.
 */
@Mixin(Font.class)
public abstract class FontMenuMixin {

    @ModifyVariable(method = "getGlyphSource", at = @At("HEAD"), argsOnly = true, require = 0)
    private FontDescription spaceclient$menuFont(FontDescription font) {
        if (!UiScale.drawing() || !FontDescription.DEFAULT.equals(font)) return font;
        var id = FontPacks.menuFont();
        return id == null ? font : new FontDescription.Resource(id);
    }
}
