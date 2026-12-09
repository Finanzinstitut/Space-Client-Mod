package gg.spaceclient.mixin;

import gg.spaceclient.ui.UiScale;

import net.minecraft.client.MouseHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The pointer in the units of a Space Client screen's canvas (UiScale), for
 * clicks, hovering and drawing alike - every place the game turns the cursor
 * into GUI units goes through these two.
 */
@Mixin(MouseHandler.class)
public abstract class MouseScaleMixin {

    @Inject(method = "getScaledXPos(Lcom/mojang/blaze3d/platform/Window;D)D", at = @At("RETURN"), cancellable = true, require = 0)
    private static void spaceclient$x(com.mojang.blaze3d.platform.Window window, double x, CallbackInfoReturnable<Double> info) {
        if (UiScale.active()) info.setReturnValue(info.getReturnValue() / UiScale.factor());
    }

    @Inject(method = "getScaledYPos(Lcom/mojang/blaze3d/platform/Window;D)D", at = @At("RETURN"), cancellable = true, require = 0)
    private static void spaceclient$y(com.mojang.blaze3d.platform.Window window, double y, CallbackInfoReturnable<Double> info) {
        if (UiScale.active()) info.setReturnValue(info.getReturnValue() / UiScale.factor());
    }
}
