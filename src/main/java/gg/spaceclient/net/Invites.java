package gg.spaceclient.net;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.host.WorldHost;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * Invitations to a hosted world, sent as a friend message with a marker the
 * client recognises: the friend's client shows "X invites you" with a join
 * button instead of the raw line, and clients that do not know the marker
 * still show a readable address.
 */
public final class Invites {
    public static final String MARK = "[Space Client] Einladung in meine Welt: ";

    /** An invitation that arrived: who, and where to. */
    public record Invite(String fromUuid, String fromName, String address, long at) {}

    private static final List<Invite> received = new ArrayList<>();

    private Invites() {}

    /** The address in a message, or null if it is not an invitation. */
    public static String addressIn(String text) {
        if (text == null || !text.startsWith(MARK)) return null;
        String address = text.substring(MARK.length()).trim();
        return address.isEmpty() || address.contains(" ") ? null : address;
    }

    /** What a chat line shows for an invitation. */
    public static String describe(String text) {
        String address = addressIn(text);
        return address == null ? text : "Einladung in meine Welt (" + address + ")";
    }

    /** Called for each new message from a friend. */
    public static synchronized boolean received(String fromUuid, String fromName, String text) {
        String address = addressIn(text);
        if (address == null) return false;
        received.removeIf(i -> i.fromUuid().equals(fromUuid));
        received.add(0, new Invite(fromUuid, fromName, address, System.currentTimeMillis()));
        while (received.size() > 5) received.remove(received.size() - 1);
        return true;
    }

    /** Invitations from the last half hour, newest first. */
    public static synchronized List<Invite> open() {
        long cutoff = System.currentTimeMillis() - 30 * 60_000L;
        received.removeIf(i -> i.at() < cutoff);
        return List.copyOf(received);
    }

    public static synchronized void dismiss(Invite invite) { received.remove(invite); }

    /** Whether this world can be handed out: hosted and reachable from outside. */
    public static boolean canInvite() {
        return WorldHost.isHosting() && !WorldHost.address().isEmpty();
    }

    /** Sends the current world's address to a friend. */
    public static boolean invite(Friends.Person friend) {
        if (!canInvite()) return false;
        Friends.send(friend.uuid(), MARK + WorldHost.address());
        return true;
    }

    /** Leaves the current world, if any, and joins the invited one. */
    public static void join(Invite invite) {
        dismiss(invite);
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            try {
                if (mc.level != null) mc.disconnect(new gg.spaceclient.ui.MainMenuScreen(), false);
            } catch (Throwable t) {
                SpaceClient.LOGGER.warn("Could not leave the world before joining: {}", t.toString());
            }
            // The next frame, once the old world is gone
            mc.execute(() -> gg.spaceclient.ui.ServersScreen.joinAddress(
                    new gg.spaceclient.ui.MainMenuScreen(), invite.fromName() + "s Welt", invite.address()));
        });
    }
}
