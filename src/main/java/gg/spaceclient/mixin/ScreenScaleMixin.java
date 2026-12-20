package gg.spaceclient.mixin;

import gg.spaceclient.ui.UiScale;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lays out and draws Space Client's screens on their own canvas (UiScale):
 * the screen is told it is larger by the factor, and its drawing is scaled
 * down by the same factor, so it fills the window exactly.
 */
@Mixin(Screen.class)
public abstract class ScreenScaleMixin {

    @ModifyVariable(method = "init(II)V", at = @At("HEAD"), ordinal = 0, argsOnly = true, require = 0)
    private int spaceclient$wide(int width) {
        return UiScale.applies((Screen) (Object) this) ? Math.round(width / UiScale.factor()) : width;
    }

    @ModifyVariable(method = "init(II)V", at = @At("HEAD"), ordinal = 1, argsOnly = true, require = 0)
    private int spaceclient$tall(int height) {
        return UiScale.applies((Screen) (Object) this) ? Math.round(height / UiScale.factor()) : height;
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"), require = 0)
    private void spaceclient$scaleIn(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        // The palette follows the setting the moment it changes, on any screen
        gg.spaceclient.ui.Theme.sync();
        if (!UiScale.applies((Screen) (Object) this)) return;
        float f = UiScale.factor();
        UiScale.setDrawing(f != 1f);
        graphics.pose().pushMatrix();
        graphics.pose().scale(f, f);
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"), require = 0)
    private void spaceclient$scaleOut(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!UiScale.applies((Screen) (Object) this)) return;
        UiScale.setDrawing(false);
        graphics.pose().popMatrix();
    }
}
