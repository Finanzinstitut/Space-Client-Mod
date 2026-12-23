package gg.spaceclient.mixin;

import gg.spaceclient.modules.FpsBoostModule;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * FPS Boost's say in what is drawn, at the first question the game asks about
 * an entity. A no here costs nothing further: no model is looked up, no pose
 * worked out, no text laid out. It used to be given at the last step, after
 * all of that had been paid for.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityCullMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    //#if MC >= 26.3
    private void spaceclient$cull(Entity entity, Frustum frustum, double x, double y, double z, float partialTicks,
                                  CallbackInfoReturnable<Boolean> cir) {
    //#else
    //$$ private void spaceclient$cull(Entity entity, Frustum frustum, double x, double y, double z,
    //$$                               CallbackInfoReturnable<Boolean> cir) {
    //#endif
        if (!FpsBoostModule.draws(entity, x, y, z)) cir.setReturnValue(false);
    }
}
