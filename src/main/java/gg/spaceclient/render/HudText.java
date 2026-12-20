package gg.spaceclient.render;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.font.FontStyle;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * Text for HUD elements that stays sharp with Inter: a real semibold face
 * instead of the game's draw-it-twice bold, and a small size rasterised at
 * that size instead of the full one scaled down. With any other font the
 * old way is kept, since only Inter ships these faces.
 */
public final class HudText {
    public static final float SMALL = 0.75f;
    private static final FontDescription BOLD = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath(SpaceClient.MOD_ID, "bold_inter"));
    private static final FontDescription SMALL_FONT = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath(SpaceClient.MOD_ID, "small_inter"));

    private HudText() {}

    public static boolean inter() {
        var settings = SpaceClient.getSettings();
        return settings != null && FontStyle.INTER.equals(settings.fontStyle());
    }

    /** The text in bold: Inter SemiBold, or the game's bold for other fonts. */
    public static MutableComponent bold(String text) {
        MutableComponent c = Component.literal(text);
        return inter() ? c.withStyle(s -> s.withFont(BOLD)) : c.withStyle(net.minecraft.ChatFormatting.BOLD);
    }

    /** The exact width of a string, without the rounding up Font.width does. */
    public static float width(Font font, String text) {
        return font.getSplitter().stringWidth(text);
    }

    /** Width of text drawn by {@link #small}. */
    public static float smallWidth(Font font, String text) {
        return width(font, text) * SMALL;
    }

    /** Text at three quarters size, its top at y like the scaled version had. */
    public static void small(GuiGraphicsExtractor graphics, Font font, String text, float x, float y, int colour) {
        graphics.pose().pushMatrix();
        try {
            if (inter()) {
                // The small face keeps the line's baseline at 7 units; scaled text had it at 7 * 0.75
                graphics.pose().translate(x, y - 7f * (1f - SMALL));
                graphics.text(font, Component.literal(text).withStyle(s -> s.withFont(SMALL_FONT)), 0, 0, colour, false);
            } else {
                graphics.pose().translate(x, y);
                graphics.pose().scale(SMALL, SMALL);
                graphics.text(font, text, 0, 0, colour, false);
            }
        } finally {
            graphics.pose().popMatrix();
        }
    }
}
