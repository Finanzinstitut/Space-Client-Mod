package gg.spaceclient;

import gg.spaceclient.config.ClientSettings;
import gg.spaceclient.config.ConfigManager;
import gg.spaceclient.module.HudModule;
import gg.spaceclient.module.ModuleManager;

import gg.spaceclient.platform.Hooks;
import gg.spaceclient.platform.Platform;

import com.mojang.blaze3d.platform.InputConstants;


import gg.spaceclient.music.MusicControls;
import gg.spaceclient.session.SessionWatcher;
import gg.spaceclient.ui.AccountsScreen;
import gg.spaceclient.ui.FlatButton;
import gg.spaceclient.ui.ScreenInjector;
import gg.spaceclient.ui.SpaceMenuScreen;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod itself, the same for every loader. Each loader's entry class in
 * gg.spaceclient.platform calls registerKeys() as early as that loader takes
 * key mappings and init() once the game is far enough along, and turns its own
 * events into calls on Hooks.
 */
public class SpaceClient {
    public static final String MOD_ID = "spaceclient";
    /**
     * Read from the jar's own metadata rather than typed in here.
     *
     * It was a hardcoded "0.1.0" through every release since, so the menu
     * footer reported the same number no matter which build was running - which
     * makes the one question worth asking when something is missing ("am I even
     * running the new jar?") impossible to answer from inside the game.
     */
    public static final String VERSION = resolveVersion();

    private static String resolveVersion() {
        try {
            return Platform.modVersion();
        } catch (Throwable ignored) {
            // A wrong version string is never worth failing to start over
            return "dev";
        }
    }
    public static final Logger LOGGER = LoggerFactory.getLogger("Space Client");

    private static ModuleManager moduleManager;
    private static ConfigManager configManager;
    private static ClientSettings settings;
    private static KeyMapping menuKey;
    /**
     * Minecraft has no default binding for the middle mouse button, so the
     * Mouse Tracker cannot read it without one. Registering it as a MOUSE-type
     * mapping also lets the player rebind it in the vanilla controls screen.
     */
    private static KeyMapping middleClickKey;
    private static KeyMapping zoomKey;
    private static KeyMapping emoteKey;
    private static KeyMapping clipKey;
    private static KeyMapping dropLockKey;

    public static ModuleManager getModuleManager() { return moduleManager; }
    public static ConfigManager getConfigManager() { return configManager; }
    public static ClientSettings getSettings() { return settings; }

    public static KeyMapping getZoomKey() { return zoomKey; }
    public static KeyMapping getClipKey() { return clipKey; }
    public static KeyMapping getDropLockKey() { return dropLockKey; }

    /** True while the middle mouse button is held. */
    public static boolean isMiddleClickDown() {
        return middleClickKey != null && middleClickKey.isDown();
    }

    private static boolean keysRegistered = false;
    private static KeyMapping.Category keyCategory;

    /** The heading the keys sit under in the controls screen. */
    public static KeyMapping.Category keyCategory() {
        registerKeys();
        return keyCategory;
    }

    /**
     * The key mappings, on their own because loaders take them at different
     * moments: Fabric while the mod starts, NeoForge and Forge from an event
     * that comes before the rest of the game is ready. Safe to call twice.
     */
    public static synchronized void registerKeys() {
        if (keysRegistered) return;
        keysRegistered = true;

        // Key mappings now take a registered Category object rather than a
        // translation key string.
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        keyCategory = category;

        menuKey = Hooks.key(new KeyMapping(
                "key.spaceclient.menu",
                gg.spaceclient.compat.Keys.KEYBOARD,
                InputConstants.KEY_RSHIFT,
                category
        ));

        middleClickKey = Hooks.key(new KeyMapping(
                "key.spaceclient.middleclick",
                InputConstants.Type.MOUSE,
                InputConstants.MOUSE_BUTTON_MIDDLE,
                category
        ));

        zoomKey = Hooks.key(new KeyMapping(
                "key.spaceclient.zoom",
                gg.spaceclient.compat.Keys.KEYBOARD,
                InputConstants.KEY_C,
                category
        ));

        // F9 because it is one of the few keys the game itself leaves alone,
        // and because it is where every other client puts this. Rebindable in
        // the game's own controls screen like the three above it.
        clipKey = Hooks.key(new KeyMapping(
                "key.spaceclient.clip",
                gg.spaceclient.compat.Keys.KEYBOARD,
                InputConstants.KEY_F9,
                category
        ));

        // B for the emote wheel, rebindable in the controls screen
        emoteKey = Hooks.key(new KeyMapping(
                "key.spaceclient.emote",
                gg.spaceclient.compat.Keys.KEYBOARD,
                InputConstants.KEY_B,
                category
        ));

        // Unbound until the player picks a key, in Drop Lock's settings or the
        // controls screen: there is no key every player could spare for it
        dropLockKey = Hooks.key(new KeyMapping(
                "key.spaceclient.droplock",
                gg.spaceclient.compat.Keys.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

    }

    /** Everything else, once the game is far enough along to read config and draw. */
    public static void init() {
        registerKeys();

        moduleManager = new ModuleManager();
        settings = new ClientSettings();
        configManager = new ConfigManager();
        configManager.load();

        // Registered before anything can join a world, which is the only
        // requirement: payload types must exist on both ends before a handler
        // is attached.
        gg.spaceclient.net.Handshake.register();

        // Space Client's own server for friends, badges and the lyrics cache:
        // a first look, so nothing waits on it if it is down
        gg.spaceclient.net.Backend.check();
        Hooks.onTick(client -> gg.spaceclient.host.WorldHost.tick());
        Hooks.onTick(client -> gg.spaceclient.font.FontPacks.tick());
        Hooks.onTick(client -> configManager.tick());

        // A button on the server list, where switching accounts is actually
        // needed - the in-game menu is out of reach from the main menu.
        Hooks.onScreenInit((client, screen, width, height) -> {
            // Playback controls belong on the chat screen, where the cursor is
            // free and the HUD element is still visible behind it.
            if (screen instanceof ChatScreen) {
                MusicControls.attach(screen);
                return;
            }

            // The resource pack screen reloads the repository while it builds
            // itself, which un-pins the font pack a moment before the list of
            // packs is drawn from it - so waiting for the next tick would mean
            // the screen shows the font as an ordinary, removable pack. Pinning
            // here and rebuilding the list is what closes that gap.
            //
            // Matched on the class name rather than an import: this screen is
            // not touched anywhere else in the mod, and a name that no longer
            // exists should quietly match nothing rather than fail the build.
            if (screen instanceof net.minecraft.client.gui.screens.packs.PackSelectionScreen) {
                gg.spaceclient.font.FontPacks.harden();
                gg.spaceclient.util.Reflect.call(screen, "updateList", "populateLists");
                return;
            }

            // The title screen is replaced rather than decorated, so it is
            // matched by name: TitleScreen is not imported anywhere else here,
            // and a class that no longer exists should quietly match nothing
            // instead of failing the build.
            //
            // Swapping the screen from inside AFTER_INIT is safe because the
            // replacement is not a TitleScreen, so the event fires once for
            // the original and never again for ours.
            if (screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    && settings.customMenu()) {
                gg.spaceclient.compat.Screens.set(new gg.spaceclient.ui.MainMenuScreen());
                return;
            }

            // The disconnect screen is where a failed login actually leaves
            // you, so that is where the retry belongs. Large networks put a
            // proxy in front of several backends, and when one is out of step
            // the login fails on that one and succeeds on the next - which is
            // why pressing this two or three times works where the first
            // attempt did not.
            if (screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen
                    && settings.customMenu()
                    && gg.spaceclient.ui.ServersScreen.hasLastServer()) {
                ScreenInjector.addWidget(screen, new FlatButton(
                        screen.width / 2 - 100, screen.height / 2 + 40, 200, 20,
                        () -> "Reconnect to "
                                + gg.spaceclient.ui.ServersScreen.lastServerName(),
                        () -> false,
                        gg.spaceclient.ui.ServersScreen::reconnectLast
                ).asAction());
                return;
            }

            // The disconnect screen goes back to the game's server list, not
            // to wherever you left from, so returning from a server dropped
            // you into vanilla's. Catching that screen wherever it appears is
            // steadier than trying to redirect the disconnect itself - which
            // sits behind an API this mod has never compiled against.
            if (screen instanceof JoinMultiplayerScreen
                    && settings.customMenu()
                    && gg.spaceclient.ui.ServersScreen.shouldReplaceVanillaList()) {
                gg.spaceclient.compat.Screens.set(new gg.spaceclient.ui.ServersScreen(
                        new gg.spaceclient.ui.MainMenuScreen()));
                return;
            }

            if (!(screen instanceof JoinMultiplayerScreen)) return;
            ScreenInjector.addWidget(screen, new FlatButton(
                    10, 10, 116, 20,
                    () -> "Space Client",
                    () -> false,
                    () -> gg.spaceclient.compat.Screens.set(new AccountsScreen(screen))
            ).asAction());
        });

        Hooks.onTick(client -> {
            // From here on the window exists, so the input system is safe to ask
            gg.spaceclient.input.RawKeyboard.markReady();

            while (menuKey.consumeClick()) {
                // The small quick menu first; the full mod menu is one click from it
                gg.spaceclient.compat.Screens.set(new gg.spaceclient.ui.QuickMenuScreen());
            }

            while (emoteKey.consumeClick()) {
                if (client.player != null) {
                    gg.spaceclient.compat.Screens.set(new gg.spaceclient.ui.EmoteWheelScreen());
                }
            }
            gg.spaceclient.emote.Emotes.tick();

            // Answered even when the module is off, so a press can say why
            // nothing happened rather than looking like a dead key
            while (clipKey.consumeClick()) {
                if (moduleManager.get("clip")
                        instanceof gg.spaceclient.modules.ClipModule clips) {
                    clips.request();
                }
            }

            while (dropLockKey.consumeClick()) {
                if (moduleManager.get("droplock")
                        instanceof gg.spaceclient.modules.DropLockModule lock) {
                    lock.togglePressed();
                }
            }

            takeOverTitleScreen(client);
            moduleManager.onTick();
            SessionWatcher.tick(client);

            // Driven here rather than from the module, because a module only
            // ticks while it is enabled - and the entry still has to be taken
            // down when the setting goes off.
            gg.spaceclient.net.NowPlayingShare.tick();

            // Separate from the above on purpose: the badge is not a module
            // and has no setting behind it, so it ticks whenever the game is
            // in a world. Its own timers keep it to a couple of calls an hour.
            gg.spaceclient.net.Presence.tick();

            // Who wears which mark. Its own clock, because the list changes far
            // more slowly than the roster does.
            gg.spaceclient.net.Friends.watchOnline();

            if (client.level != null && !inWorld) {
                inWorld = true;
                // Signs in to the friends server in the background, so requests
                // and messages can be announced without opening the screen
                gg.spaceclient.net.Friends.wake();
                // Joining is the moment the list is about to matter, so it is
                // re-read here rather than at the next turn of its own clock.
                gg.spaceclient.net.Badges.refreshSoon();
            } else if (client.level == null) {
                inWorld = false;
            }
            gg.spaceclient.net.Badges.tick();

            if (client.player != null) {
                String name;
                try {
                    name = client.player.getName().getString();
                } catch (Throwable ignored) {
                    name = null;
                }
                gg.spaceclient.net.Badges.checkOwn(client.player.getUUID(), name);
            }
            gg.spaceclient.net.Twitch.tick();

            // The window only exists once the game is running, so the hook is
            // installed on the first tick rather than during initialisation.
            gg.spaceclient.input.RawMouse.install();

            // Same reasoning one step further: the pack repository is not
            // necessarily built during initialisation. This runs once and
            // usually does nothing, because Minecraft has already restored the
            // font pack from its own options.
            gg.spaceclient.font.FontPacks.sync();

            // Every reload of the pack repository - F3+T, another mod, the
            // resource pack screen opening - throws away the pack objects and
            // builds new ones, which loses the lock on the font pack. This puts
            // it back. In the settled case it is a pointer comparison.
            gg.spaceclient.font.FontPacks.harden();
        });

        // Our elements draw just before the chat, so the HUD API handles layering.
        Hooks.hudBeforeChat(SpaceClient::renderHud);

        // The totem pop goes after, not before. It marks the moment you did not
        // die, and a line of chat arriving at the same time should not be drawn
        // over the top of it - which is exactly what happens to anything sitting
        // in the layer above.
        Hooks.hudAfterChat(SpaceClient::renderTotem);

        LOGGER.info("Space Client {} ready on {}", VERSION, Platform.loader());
    }

    /**
     * The totem pop, in its own pass above everything else the HUD draws.
     *
     * Not a HUD element in the draggable sense: it belongs in the middle of the
     * screen rather than wherever somebody put it, so there is nothing to
     * position and no place for it in the loop below.
     */
    /** Whether the last tick was inside a world, so joining can be spotted. */
    private static boolean inWorld = false;

    private static void renderTotem(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        Minecraft client = Minecraft.getInstance();
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();

        // Above the rest of the HUD, same as the totem: a message that only
        // shows for five seconds cannot afford to be drawn under a chat line.
        gg.spaceclient.render.Notifications.draw(graphics, width, height);

        if (!(moduleManager.get("totempop") instanceof gg.spaceclient.modules.TotemPopModule totem)) {
            return;
        }
        if (!totem.isEnabled()) return;

        totem.draw(graphics, width, height);
    }

    private static void renderHud(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        Minecraft client = Minecraft.getInstance();
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();

        for (HudModule module : moduleManager.getHudModules()) {
            if (!module.isEnabled()) continue;

            // Each element in a layer of its own. The game places everything
            // drawn by testing it against what is already in its layer, so
            // with the whole HUD in one layer the cost grew with the square of
            // the shapes on screen. One layer per element keeps each test to
            // the element's own handful. Drawing order is unchanged: later
            // layers go on top, as later draws always did.
            graphics.nextStratum();

            // Timed per element, so the diagnostics page can say which one
            // costs the frames instead of the HUD as a whole being blamed
            long start = System.nanoTime();
            module.draw(graphics, module.getX(width), module.getY(height));
            gg.spaceclient.util.HudCost.record(module.getId(), System.nanoTime() - start);
        }
    }

    /**
     * Puts our menu back whenever the game's own title screen is showing.
     *
     * The swap already happens in AFTER_INIT, and on the very first screen of
     * the session that swap did not stick: the game shows the title screen
     * behind a loading overlay, and when the overlay finishes it sets the
     * screen it captured - the original title screen - back over ours. So the
     * launcher started into vanilla's menu, and ours only appeared once you
     * had been to Multiplayer and back, because by then no overlay was left to
     * undo it.
     *
     * Checking every tick fixes that without having to know which of the two
     * ran last. It is also the same approach the multiplayer list already
     * takes, for the same reason: catching a screen wherever it appears is
     * steadier than trying to win a race against the code that opened it.
     *
     * Costs one field read and a string comparison per tick while the title
     * screen is up, and one class-name check otherwise.
     */
    private static void takeOverTitleScreen(net.minecraft.client.Minecraft client) {
        if (!settings.customMenu()) return;

        net.minecraft.client.gui.screens.Screen now = gg.spaceclient.util.Screens.current();
        if (now == null) return;
        if (!(now instanceof net.minecraft.client.gui.screens.TitleScreen)) return;

        gg.spaceclient.compat.Screens.set(new gg.spaceclient.ui.MainMenuScreen());
    }

}
