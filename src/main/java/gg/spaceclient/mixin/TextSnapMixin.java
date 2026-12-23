package gg.spaceclient.mixin;

import gg.spaceclient.font.FontPacks;
import gg.spaceclient.ui.UiScale;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.FormattedCharSequence;

import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Puts the menus' text on whole pixels.
 *
 * At a menu scale like 1.5 or 1.75 most positions fall between two pixels, and
 * a glyph drawn there is smeared over both: some strokes came out twice as
 * thick as others. The glyphs themselves are made for this scale already, so
 * once a line starts on a pixel every letter in it lies pixel on pixel.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class TextSnapMixin {

    //#if MC >= 26.1
    private static final String TEXT = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V";
    private static final String STATE = "Lnet/minecraft/client/renderer/state/gui/GuiTextRenderState;";
    //#else
    //$$ private static final String TEXT = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V";
    //$$ private static final String STATE = "Lnet/minecraft/client/gui/render/state/GuiTextRenderState;";
    //#endif

    @ModifyArg(method = TEXT, at = @At(value = "INVOKE", target = STATE
            + "<init>(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;Lorg/joml/Matrix3x2fc;IIIIZZLnet/minecraft/client/gui/navigation/ScreenRectangle;)V"),
            index = 2, require = 0)
    private Matrix3x2fc spaceclient$snap(Font font, FormattedCharSequence text, Matrix3x2fc pose, int x, int y,
                                         int colour, int background, boolean shadow, boolean seeThrough,
                                         ScreenRectangle clip) {
        if (!UiScale.drawing() || !FontPacks.smoothText()) return pose;
        // Turned or skewed text has no pixel rows to line up with
        if (pose.m01() != 0f || pose.m10() != 0f) return pose;
        float game = FontPacks.windowScale();
        float left = (pose.m00() * x + pose.m20()) * game;
        // Letters stand on the baseline, seven units down, so that is what has
        // to meet a pixel edge - the top of the line does not
        float base = (pose.m11() * (y + 7) + pose.m21()) * game;
        float dx = (Math.round(left) - left) / game;
        float dy = (Math.round(base) - base) / game;
        if (dx == 0f && dy == 0f) return pose;
        Matrix3x2f out = new Matrix3x2f(pose);
        out.m20 += dx;
        out.m21 += dy;
        return out;
    }
}
