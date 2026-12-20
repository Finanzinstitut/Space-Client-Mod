package gg.spaceclient.host;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.util.Screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.HttpUtil;
import net.minecraft.world.level.GameType;

import java.util.concurrent.CompletableFuture;

/**
 * Opens the current singleplayer world to other people.
 *
 * Minecraft already does the hard part: publishServer starts listening on a
 * port and handles logins. The only thing missing for someone outside the house
 * is a route in: Tunnel, through Space Client's server, which needs nothing
 * from the router; Upnp when that server cannot be reached.
 *
 * MultiplayerScope has exactly two values on this version, OFF and LAN. There
 * is no "public" setting, and none is needed - LAN only controls whether the
 * world is announced to the local network. The socket it opens is reachable
 * from anywhere the router allows.
 */
public final class WorldHost {

    /** What to tell the player, once hosting has been attempted. */
    private static volatile String status = "not hosting";

    /** The address to hand to friends, empty when there is none. */
    private static volatile String address = "";

    private static volatile int port = 0;
    private static volatile boolean mapped = false;
    private static volatile boolean tunneled = false;
    private static volatile boolean working = false;

    /**
     * Whether accounts without a Mojang session may join.
     *
     * Off by default, and it stays a per session choice rather than something
     * saved: switching authentication off is the kind of thing that should be
     * decided deliberately each time, not inherited from a decision made weeks
     * ago and forgotten.
     */
    private static volatile boolean allowOffline = false;

    /**
     * Only the host's Space Client friends may stay in the world. Anyone else
     * is sent away with a line saying why, a tick after they arrive.
     */
    private static volatile boolean friendsOnly = false;

    public static boolean friendsOnly() { return friendsOnly; }

    public static void setFriendsOnly(boolean value) { friendsOnly = value; }

    public static boolean allowsOffline() { return allowOffline; }

    public static void setAllowOffline(boolean value) { allowOffline = value; }

    public static String status() { return status; }
    public static String address() { return address; }
    public static boolean busy() { return working; }

    public static boolean isHosting() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        return server != null && server.isPublished();
    }

    /**
     * Publishes the world, then tries to make it reachable from outside.
     *
     * The publish itself happens on the game thread because it touches the
     * server; the router conversation runs after it, on its own thread, since
     * discovery alone can take three seconds and the game would visibly stall.
     */
    public static void host(GameType mode, boolean cheats) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();

        if (server == null) {
            status = "no singleplayer world is running";
            return;
        }
        if (server.isPublished()) {
            status = "already hosting on port " + server.getPort();
            return;
        }

        working = true;
        status = "opening the world...";

        try {
            port = HttpUtil.getAvailablePort();
            //#if MC >= 26.3
            // 26.3 sets the joining players' mode on the world first, then
            // opens the port - the same two calls the game's own screen makes
            server.setWorldGameType(mode);
            boolean opened = server.publishServer(
                    MinecraftServer.MultiplayerScope.LAN, cheats, port);
            //#elseif MC >= 26.2
            //$$ boolean opened = server.publishServer(
            //$$         MinecraftServer.MultiplayerScope.LAN, mode, cheats, port);
            //#else
            //$$ boolean opened = server.publishServer(mode, cheats, port);
            //#endif

            if (!opened) {
                working = false;
                status = "Minecraft could not open the port";
                return;
            }

        } catch (Throwable t) {
            working = false;
            status = "could not open the world: " + t.getMessage();
            SpaceClient.LOGGER.warn("publishServer failed", t);
            return;
        }

        // From here the world is already playable on the local network, so a
        // failure past this point is worth reporting but not worth undoing
        say("§bSpace Client §7- world opened on port §f" + port);

        if (allowOffline) {
            say("§eOffline accounts are allowed. §7Anyone reaching this world can "
                    + "pick any name, including one already an operator.");
        }

        int opened = port;
        CompletableFuture.runAsync(() -> {
            try {
                // First through Space Client's server: nothing to set up in
                // the router, and the address is the same every time
                try {
                    String via = Tunnel.open(opened,
                            changed -> { address = changed; status = "hosting at " + changed; },
                            lost -> { status = "tunnel lost: " + lost; say("§c" + lost); });
                    tunneled = true;
                    address = via;
                    status = "hosting at " + via;
                    say("§7Friends can join at §a" + via + " §8(Multiplayer -> Direct Connection)");
                    say("§8Through the Space Client server - no router settings needed.");
                    return;
                } catch (Throwable t) {
                    SpaceClient.LOGGER.info("World tunnel not available ({}), trying the router", t.getMessage());
                }

                String external = Upnp.map(opened);

                if (external.isEmpty()) {
                    mapped = false;
                    address = "";
                    status = Upnp.reason();

                    say("§7Only reachable on your local network. §f" + Upnp.reason());
                    say("§7The Space Client server could not be reached either, so the "
                            + "world is not reachable from outside right now.");
                    return;
                }

                mapped = true;
                address = external + ":" + opened;
                status = "hosting at " + address;

                say("§7Friends can join at §a" + address);
                say("§8Anyone with this address can attempt to connect.");

            } catch (Throwable t) {
                status = "router step failed: " + t.getMessage();
            } finally {
                working = false;
            }
        });
    }

    /**
     * Each tick: a world left without "Close world" (quit to title) takes the
     * tunnel down with it, so its address stops leading anywhere.
     */
    public static void tick() {
        if (friendsOnly && isHosting()) {
            for (var player : HostAdmin.players()) {
                if (HostAdmin.isHost(player)) continue;
                if (gg.spaceclient.net.Friends.isFriend(player.getUUID().toString())) continue;
                HostAdmin.kick(player, "Diese Welt ist nur für Freunde des Hosts offen.");
            }
        }
        if (tunneled && !isHosting()) {
            Tunnel.close();
            tunneled = false;
            address = "";
            status = "not hosting";
        }
    }

    /** Closes the world again and takes the port mapping down. */
    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();

        int opened = port;
        boolean hadMapping = mapped;

        try {
            //#if MC >= 26.2
            if (server != null && server.isPublished()) server.unpublishServer();
            //#else
            //$$ // The game has no way to close a LAN world again before 26.2; the
            //$$ // port stays open until the world is left
            //$$ if (server != null && server.isPublished()) SpaceClient.LOGGER.info("LAN stays open until the world is closed on this version");
            //#endif
        } catch (Throwable t) {
            SpaceClient.LOGGER.warn("unpublishServer failed: {}", t.getMessage());
        }

        if (tunneled) Tunnel.close();
        tunneled = false;
        address = "";
        mapped = false;
        status = "not hosting";
        say("§bSpace Client §7- world closed");

        if (hadMapping) {
            CompletableFuture.runAsync(() -> Upnp.unmap(opened));
        }
    }

    /** Writes a line into the player's own chat. Nothing leaves this machine. */
    private static void say(String text) {
        Minecraft.getInstance().execute(() -> Screens.chat(text));
    }

    private WorldHost() {}
}
