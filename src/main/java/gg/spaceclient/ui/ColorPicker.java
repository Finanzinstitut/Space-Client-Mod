package gg.spaceclient.ui;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.module.Module;
import gg.spaceclient.setting.ColorSetting;
import gg.spaceclient.setting.Setting;
import gg.spaceclient.setting.SettingGroup;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Everything for one colour setting, laid out in a fixed grid so nothing
 * overlaps: the wheel with its brightness bar on the left; on the right the
 * opacity, the hex code (type one in, or copy the one picked), a button that
 * gives every module the same colour for this setting, and ready-made colours.
 */
public final class ColorPicker {
    public static final int LABEL_H = 14;
    private static final int WHEEL = 88;
    /** Under the wheel, where it says how to pick while it follows the pointer. */
    private static final int HINT_H = 14;
    private static final int COLUMN_GAP = 12;
    private static final int OPACITY_H = 32;
    private static final int FIELD_H = 18;
    private static final int FIELD_W = 86;
    private static final int SWATCH = 13;
    private static final int SWATCH_GAP = 4;

    /** The ready-made colours: vivid hues, then deeper and brighter ones, then neutrals and pastels. */
    public static final int[] PALETTE = {
            // vivid, round the colour wheel
            0xFF3B30, 0xFF6A00, 0xFF9500, 0xFFC107, 0xFFEB3B, 0xC6FF00, 0x22C55E,
            0x10B981, 0x14B8A6, 0x06B6D4, 0x3B82F6, 0x7C5CFF, 0xEC4899,
            // deep
            0xB91C1C, 0xC2410C, 0xB45309, 0xA16207, 0x4D7C0F, 0x15803D, 0x047857,
            0x0F766E, 0x0E7490, 0x1D4ED8, 0x1E3A8A, 0x6D28D9, 0x9D174D,
            // light
            0xFCA5A5, 0xFDBA74, 0xFCD34D, 0xFDE68A, 0xD9F99D, 0x86EFAC, 0x6EE7B7,
            0x5EEAD4, 0x67E8F9, 0x93C5FD, 0xA5B4FC, 0xC4B5FD, 0xF9A8D4,
            // neutrals and a few named ones: crimson, gold, silver, bronze, brown, turquoise
            0xFFFFFF, 0xE5E7EB, 0x9CA3AF, 0x6B7280, 0x374151, 0x111827, 0x000000,
            0xDC143C, 0xFFD700, 0xC0C0C0, 0xCD7F32, 0x92400E, 0x40E0D0,
    };
    /** Thirteen to a row, so the palette's four rows each read as one family. */
    private static final int COLUMNS = 13;

    private final ColorSetting setting;
    private final Runnable save;
    private final boolean applyToAll;
    private final int x, y, width;
    private final int columnX, columnW;
    private final int fieldY;
    private final int height;

    private ColorWheel wheel;
    private EditBox hex;
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private boolean syncing = false;
    private long copiedAt = 0;
    private long appliedAt = 0;
    private int appliedCount = 0;

    private ColorPicker(ColorSetting setting, Runnable save, boolean opacity, boolean applyToAll,
                        int x, int y, int width) {
        this.setting = setting;
        this.save = save;
        this.applyToAll = applyToAll;
        this.x = x;
        this.y = y;
        this.width = width;
        this.columnX = x + ColorWheel.widthFor(WHEEL) + COLUMN_GAP;
        this.columnW = width - (columnX - x);
        int top = y + LABEL_H;
        this.fieldY = top + (opacity ? OPACITY_H + 6 : 0);
        int swatchY = fieldY + FIELD_H + 8;
        int rows = (PALETTE.length + columns() - 1) / columns();
        int columnBottom = swatchY + rows * (SWATCH + SWATCH_GAP) - SWATCH_GAP;
        int wheelBottom = top + WHEEL + HINT_H;
        this.height = Math.max(columnBottom, wheelBottom) - y;
    }

    private int columns() { return COLUMNS; }

    /** The rows height for a picker of this width; the same layout the picker will use. */
    public static int heightFor(int width, boolean opacity) {
        return new ColorPicker(new ColorSetting("", "", "", 0), () -> { }, opacity, false, 0, 0, width).height;
    }

    /**
     * Lays the picker out at (x, y) with the label row on top, hands each
     * widget to the screen, and returns the picker for its per-frame drawing.
     */
    public static ColorPicker add(Consumer<AbstractWidget> adder, Font font, int x, int y, int width,
                                  ColorSetting setting, boolean opacity, boolean applyToAll, Runnable save) {
        ColorPicker p = new ColorPicker(setting, save, opacity, applyToAll, x, y, width);
        p.build(adder, font, opacity);
        return p;
    }

    private void build(Consumer<AbstractWidget> adder, Font font, boolean opacity) {
        int top = y + LABEL_H;
        wheel = new ColorWheel(x, top, WHEEL, setting, save);
        put(adder, wheel);

        if (opacity) {
            put(adder, new SliderRow(columnX, top, columnW, OPACITY_H, "Opacity", setting.getAlpha(), 255, value -> {
                setting.setComponents(value, setting.getRed(), setting.getGreen(), setting.getBlue());
                save.run();
            }));
        }

        // The hex code: shows the colour picked anywhere, takes one typed in
        int fieldW = FIELD_W;
        hex = new EditBox(font, columnX + 8, fieldY + (FIELD_H - 8) / 2, fieldW - FIELD_H - 10, 10, Component.literal("Hex"));
        hex.setBordered(false);
        hex.setMaxLength(9);
        hex.setTextColor(Theme.TEXT);
        hex.setTextShadow(false);
        hex.setValue(code());
        hex.setResponder(this::typed);
        put(adder, hex);

        int buttonsX = columnX + fieldW + 4;
        int buttonsW = columnW - fieldW - 4;
        int copyW = applyToAll ? Math.min(buttonsW / 2, 62) : buttonsW;
        put(adder, new FlatButton(buttonsX, fieldY, copyW, FIELD_H,
                () -> System.currentTimeMillis() - copiedAt < 1500 ? "Kopiert" : "Kopieren",
                () -> System.currentTimeMillis() - copiedAt < 1500,
                this::copy).compact());
        if (applyToAll) {
            put(adder, new FlatButton(buttonsX + copyW + 4, fieldY, buttonsW - copyW - 4, FIELD_H,
                    () -> System.currentTimeMillis() - appliedAt < 2000 ? appliedCount + " Module" : "Für alle",
                    () -> System.currentTimeMillis() - appliedAt < 2000,
                    this::applyEverywhere).compact());
        }

        int swatchY = fieldY + FIELD_H + 8;
        int cols = columns();
        // Spread over the full column width rather than bunched at the left
        int step = cols > 1 ? (columnW - SWATCH) / (cols - 1) : 0;
        for (int i = 0; i < PALETTE.length; i++) {
            int rgb = PALETTE[i];
            int sx = columnX + (i % cols) * step;
            int sy = swatchY + (i / cols) * (SWATCH + SWATCH_GAP);
            put(adder, new ColorSwatch(sx, sy, SWATCH, rgb, setting::get, () -> pick(rgb)));
        }
    }

    private void put(Consumer<AbstractWidget> adder, AbstractWidget widget) {
        widgets.add(widget);
        adder.accept(widget);
    }

    public int height() { return height; }
    public int top() { return y; }
    public List<AbstractWidget> widgets() { return widgets; }
    public ColorSetting setting() { return setting; }

    /** Whether the whole picker lies between the two lines; it is shown whole or not at all. */
    public boolean fits(int upper, int lower) { return y >= upper && y + height <= lower; }

    public void setVisible(boolean visible) {
        for (AbstractWidget widget : widgets) widget.visible = visible;
    }

    private String code() {
        return String.format(Locale.ROOT, "#%06X", setting.get() & 0xFFFFFF);
    }

    private void typed(String value) {
        if (syncing) return;
        String text = value.trim();
        if (text.startsWith("#")) text = text.substring(1);
        if (!text.matches("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}|[0-9a-fA-F]{3}")) return;
        if (text.length() == 3) {
            text = "" + text.charAt(0) + text.charAt(0) + text.charAt(1) + text.charAt(1) + text.charAt(2) + text.charAt(2);
        }
        long parsed = Long.parseLong(text, 16);
        int argb = text.length() == 8 ? (int) parsed : (setting.get() & 0xFF000000) | (int) parsed;
        setting.set(argb);
        wheel.refresh();
        save.run();
    }

    private void pick(int rgb) {
        setting.set((setting.get() & 0xFF000000) | rgb);
        wheel.refresh();
        save.run();
    }

    private void copy() {
        try {
            Minecraft.getInstance().keyboardHandler.setClipboard(code());
            copiedAt = System.currentTimeMillis();
        } catch (Throwable ignored) {
            // No clipboard on this system: the code stays readable in the field
        }
    }

    /** The same colour for this setting in every module that has it. */
    private void applyEverywhere() {
        int count = 0;
        var manager = SpaceClient.getModuleManager();
        if (manager == null) return;
        for (Module module : manager.getAll()) {
            boolean touched = false;
            for (Setting s : allOf(module)) {
                if (s instanceof ColorSetting other && other != setting && other.getId().equals(setting.getId())) {
                    other.set(setting.get());
                    touched = true;
                }
            }
            if (touched) count++;
        }
        appliedCount = count;
        appliedAt = System.currentTimeMillis();
        save.run();
    }

    private static List<Setting> allOf(Module module) {
        List<Setting> out = new ArrayList<>(module.getSettings());
        for (SettingGroup group : module.getGroups()) out.addAll(group.settings());
        return out;
    }

    /**
     * Before the widgets: the field's plate and the colour as a chip, and the
     * code kept in step with the wheel and the swatches while nobody is typing.
     */
    public void drawUnder(GuiGraphicsExtractor graphics) {
        if (hex == null || !hex.visible) return;
        hex.setTextColor(Theme.TEXT);
        if (!hex.isFocused()) {
            String code = code();
            if (!code.equalsIgnoreCase(hex.getValue())) {
                syncing = true;
                hex.setValue(code);
                syncing = false;
            }
        }
        int fieldW = FIELD_W;
        int ring = hex.isFocused() ? Theme.accent() : Theme.BORDER;
        Glass.flat(graphics, columnX, fieldY, fieldW, FIELD_H, ring, FIELD_H / 2);
        Glass.flat(graphics, columnX + 1, fieldY + 1, fieldW - 2, FIELD_H - 2, Theme.CARD | 0xFF000000, FIELD_H / 2 - 1);
        // The colour itself, at the end of the field
        int dot = FIELD_H - 8;
        Glass.flat(graphics, columnX + fieldW - dot - 5, fieldY + 4, dot, dot, Theme.ink(50), dot / 2);
        Glass.flat(graphics, columnX + fieldW - dot - 4, fieldY + 5, dot - 2, dot - 2, setting.get() | 0xFF000000, dot / 2 - 1);
    }
}
