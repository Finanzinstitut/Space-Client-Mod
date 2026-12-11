package gg.spaceclient.compat;

import gg.spaceclient.platform.Hooks;

/**
 * MineOS, the phone OS (Finanzinstitut/Mine-OS), is nested in the Fabric jar
 * for 26.3 (see gradle/mod.gradle). Fabric loads a nested mod only if its
 * requirements are met - Fabric Loader 0.20.1 and Fabric API - and otherwise
 * leaves it out without a word. This says so once, in chat, so a phone that
 * never appears has a reason.
 */
public final class MineOS {

    private static boolean told = false;

    private MineOS() {}

    public static void init() {
        //#if FABRIC && MC >= 26.3
        Hooks.onJoin(() -> {
            if (told) return;
            String key = null;
            if (!gg.spaceclient.platform.Platform.isModLoaded("mineos")) {
                key = "spaceclient.mineos.missing";
            } else if (!nested()) {
                // A MineOS put into the mods folder by hand: Fabric prefers it
                // over the built-in one, and every build is called 1.0.0, so an
                // old copy hides every update
                key = "spaceclient.mineos.shadowed";
            }
            if (key == null) return;
            told = true;
            String message = key;
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null) mc.player.sendSystemMessage(net.minecraft.network.chat.Component
                        .translatable(message)
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            });
        });
        //#endif
    }

    //#if FABRIC && MC >= 26.3
    /** Whether the MineOS that loaded is the one inside Space Client. */
    private static boolean nested() {
        try {
            return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("mineos")
                    .map(c -> c.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.NESTED)
                    .orElse(true);
        } catch (Throwable t) {
            return true;
        }
    }
    //#endif
}
