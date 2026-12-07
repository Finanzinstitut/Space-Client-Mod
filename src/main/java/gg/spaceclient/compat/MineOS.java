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
            if (told || gg.spaceclient.platform.Platform.isModLoaded("mineos")) return;
            told = true;
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null) mc.player.sendSystemMessage(net.minecraft.network.chat.Component
                        .translatable("spaceclient.mineos.missing")
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            });
        });
        //#endif
    }
}
