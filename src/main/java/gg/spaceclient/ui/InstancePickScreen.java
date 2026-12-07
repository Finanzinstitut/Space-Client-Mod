package gg.spaceclient.ui;

import gg.spaceclient.session.LauncherAccount;
import gg.spaceclient.session.LauncherInstances;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Pick an instance to start as an account, from the Accounts screen. The
 * launcher does the starting (LauncherInstances.requestStart), so this
 * game keeps running beside the new one - the same instance included.
 */
public class InstancePickScreen extends Screen {

    private final Screen parent;
    private final LauncherAccount account;
    private List<LauncherInstances.Instance> instances = List.of();
    private final List<SettingsTile> tiles = new ArrayList<>();
    private long openedAt = 0L;
    private int scrollRow = 0;
    private int rowCount = 0;

    /** The last request, to see whether the launcher took it. */
    private Path pending = null;
    private long pendingSince = 0L;
    private String status = "";
    private int statusColour = Theme.TEXT_DIM;

    public InstancePickScreen(Screen parent, LauncherAccount account) {
        super(Component.literal("Start an instance"));
        this.parent = parent;
        this.account = account;
    }

    @Override
    protected void init() {
        if (openedAt == 0L) openedAt = System.currentTimeMillis();
        instances = LauncherInstances.load();
        tiles.clear();

        int columns = ScreenChrome.columnsFor(this.width);
        int left = ScreenChrome.blockLeft(this.width, columns);
        int blockWidth = columns * ScreenChrome.TILE_W + (columns - 1) * ScreenChrome.GAP;
        int bottom = ScreenChrome.bottomRow(this.height);

        this.addRenderableWidget(new FlatButton(left, bottom, blockWidth, 24,
                () -> "Back", () -> false, this::onClose).asAction());

        int visible = ScreenChrome.rowsBetween(bottom - ScreenChrome.GAP - 14, ScreenChrome.TILE_H);
        rowCount = (instances.size() + columns - 1) / columns;
        scrollRow = Math.max(0, Math.min(Math.max(0, rowCount - visible), scrollRow));

        for (int slot = 0; slot < visible; slot++) {
            int row = scrollRow + slot;
            if (row >= rowCount) break;
            for (int column = 0; column < columns; column++) {
                int index = row * columns + column;
                if (index >= instances.size()) break;
                LauncherInstances.Instance instance = instances.get(index);
                boolean here = LauncherInstances.isThisGame(instance);
                String loader = instance.loader().isEmpty() ? "vanilla" : instance.loader();
                SettingsTile tile = new SettingsTile(
                        left + column * (ScreenChrome.TILE_W + ScreenChrome.GAP),
                        ScreenChrome.TOP + slot * (ScreenChrome.TILE_H + ScreenChrome.GAP),
                        ScreenChrome.TILE_W, ScreenChrome.TILE_H,
                        instance.name(),
                        loader + " " + instance.mcVersion() + (here ? "  ·  this game" : ""),
                        SettingsTile.Mark.CLIENT,
                        () -> start(instance)
                ).withSelected(() -> here);
                tile.setAppear(0f);
                tiles.add(tile);
                this.addRenderableWidget(tile);
            }
        }
    }

    private void start(LauncherInstances.Instance instance) {
        try {
            pending = LauncherInstances.requestStart(instance, account);
            pendingSince = System.currentTimeMillis();
            status = "Asked the launcher to start " + instance.name() + " as " + account.username() + "...";
            statusColour = Theme.TEXT_DIM;
        } catch (Exception e) {
            pending = null;
            status = "Could not ask the launcher: " + e.getMessage();
            statusColour = Theme.LOCKED;
        }
    }

    private boolean scrollBy(double amount) {
        int visible = ScreenChrome.rowsBetween(
                ScreenChrome.bottomRow(this.height) - ScreenChrome.GAP - 14, ScreenChrome.TILE_H);
        int max = Math.max(0, rowCount - visible);
        if (max <= 0) return false;
        int before = scrollRow;
        scrollRow = Math.max(0, Math.min(max, scrollRow - (int) Math.signum(amount)));
        if (scrollRow != before) this.rebuildWidgets();
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return scrollBy(scrollY);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return scrollBy(amount);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        ScreenChrome.background(graphics, this.width, this.height, mouseX, mouseY, delta);
        long now = System.currentTimeMillis() - openedAt;
        for (int i = 0; i < tiles.size(); i++) tiles.get(i).setAppear(ScreenChrome.appearAt(now, i));

        ScreenChrome.header(graphics, this.font, this.width,
                "Start an instance", "As " + account.username() + " - pick one, this game keeps running");

        if (instances.isEmpty()) {
            String note = "No instances found - start the game from the Space Client launcher.";
            graphics.text(this.font, note, (this.width - this.font.width(note)) / 2,
                    ScreenChrome.TOP + 10, Theme.TEXT_DIM, false);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        // The launcher deletes a request as soon as it takes it
        if (pending != null) {
            if (!Files.exists(pending)) {
                status = "The launcher is starting it - the new window opens in a moment.";
                statusColour = Theme.CYAN;
                pending = null;
            } else if (System.currentTimeMillis() - pendingSince > 6000) {
                status = "The launcher is not running - open it within two minutes and it starts the game.";
                statusColour = Theme.LOCKED;
            }
        }
        if (!status.isEmpty()) {
            graphics.text(this.font, status, (this.width - this.font.width(status)) / 2,
                    ScreenChrome.bottomRow(this.height) - 14, statusColour, false);
        }
    }

    @Override
    public void onClose() {
        gg.spaceclient.compat.Screens.set(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
