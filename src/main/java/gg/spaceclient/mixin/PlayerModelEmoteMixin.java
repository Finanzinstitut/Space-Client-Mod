package gg.spaceclient.mixin;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Emotes: after the game has posed a player for this frame, an emote that is
 * playing replaces the angles of the limbs it moves (see emote/Emotes).
 */
@Mixin(PlayerModel.class)
public abstract class PlayerModelEmoteMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V",
            at = @At("TAIL"), require = 0)
    private void spaceclient$emote(AvatarRenderState state, CallbackInfo ci) {
        try {
            gg.spaceclient.emote.Emotes.apply((PlayerModel) (Object) this, state);
        } catch (Throwable ignored) {
            // A broken emote must never take a player's model down with it
        }
    }
}
