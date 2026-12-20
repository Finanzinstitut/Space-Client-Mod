package gg.spaceclient.emote;

import gg.spaceclient.SpaceClient;
import gg.spaceclient.net.Backend;
import gg.spaceclient.net.Presence;
import gg.spaceclient.net.SpaceApi;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Emotes: which ones there are, who is playing one, and the pose that puts
 * on a player's model.
 *
 * Three sources, merged by id: the built-in ones shipped in the jar, the
 * custom ones the Space Client server hands out (everyone gets those), and
 * JSON files in config/spaceclient/emotes (yours only, for trying one out).
 *
 * Playing one tells the server, and every client near you that runs Space
 * Client asks the server which of the players it can see are mid-emote - so
 * they see it too. Without the server the emote still plays for you.
 */
public final class Emotes {

    private static final String[] BUILT_IN = {
            "wave", "clap", "cheer", "dance", "salute", "facepalm", "shrug", "point", "dab", "think", "bow", "zombie"};

    private static final Map<String, EmoteDef> all = new ConcurrentHashMap<>();
    private static volatile boolean loaded = false;

    /** A play: which emote, and when it started on this machine's clock. */
    private record Play(EmoteDef def, long startedAt) {}

    private static volatile Play mine = null;
    private static final Map<UUID, Play> others = new ConcurrentHashMap<>();

    private static long nextPoll = 0;
    private static long nextList = 0;
    private static volatile boolean polling = false;
    private static net.minecraft.client.CameraType cameraBefore = null;

    private Emotes() {}

    // ---------------------------------------------------------------- the list

    /** Every emote there is, in a stable order: built-in first, then the rest by name. */
    public static List<EmoteDef> list() {
        ensureLoaded();
        List<EmoteDef> out = new ArrayList<>();
        for (String id : BUILT_IN) if (all.containsKey(id)) out.add(all.get(id));
        List<EmoteDef> rest = new ArrayList<>();
        for (EmoteDef def : all.values()) if (!isBuiltIn(def.id)) rest.add(def);
        rest.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        out.addAll(rest);
        return out;
    }

    public static EmoteDef get(String id) { ensureLoaded(); return all.get(id); }

    private static boolean isBuiltIn(String id) {
        for (String b : BUILT_IN) if (b.equals(id)) return true;
        return false;
    }

    /** Where your own custom emotes go. */
    public static Path localFolder() {
        return gg.spaceclient.platform.Platform.configDir().resolve("spaceclient").resolve("emotes");
    }

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        for (String id : BUILT_IN) {
            try (InputStream in = Emotes.class.getResourceAsStream("/assets/spaceclient/emotes/" + id + ".json")) {
                if (in == null) continue;
                JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                EmoteDef def = EmoteDef.parse(json, "built-in");
                if (def != null) all.put(def.id, def);
            } catch (Exception e) {
                SpaceClient.LOGGER.warn("Emote {} could not be read", id, e);
            }
        }
        reloadLocal();
    }

    /** Reads config/spaceclient/emotes again; returns how many were found. */
    public static int reloadLocal() {
        Path dir = localFolder();
        int count = 0;
        try {
            Files.createDirectories(dir);
            try (var files = Files.list(dir)) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    if (!file.toString().endsWith(".json")) continue;
                    try {
                        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                        EmoteDef def = EmoteDef.parse(json, "local");
                        if (def != null) { all.put(def.id, def); count++; }
                        else SpaceClient.LOGGER.warn("Emote file {} is not a playable emote", file.getFileName());
                    } catch (Exception e) {
                        SpaceClient.LOGGER.warn("Emote file {} could not be read: {}", file.getFileName(), e.toString());
                    }
                }
            }
        } catch (Exception e) {
            SpaceClient.LOGGER.warn("Emote folder could not be read: {}", e.toString());
        }
        return count;
    }

    // ---------------------------------------------------------------- playing

    public static void play(String id) {
        EmoteDef def = get(id);
        if (def == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mine = new Play(def, System.currentTimeMillis());
        // Turned round so you see yourself do it; put back when it ends
        if (SpaceClient.getSettings().emoteCamera() && cameraBefore == null) {
            cameraBefore = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        }
        send("POST", "{\"emote\":\"" + def.id + "\"}");
    }

    public static void stop() {
        if (mine == null) return;
        mine = null;
        restoreCamera();
        send("DELETE", null);
    }

    public static boolean playing() { return mine != null; }

    public static String playingName() { Play p = mine; return p == null ? "" : p.def.name; }

    private static void restoreCamera() {
        if (cameraBefore != null) {
            Minecraft.getInstance().options.setCameraType(cameraBefore);
            cameraBefore = null;
        }
    }

    private static void send(String method, String body) {
        if (!Backend.up()) return;
        Thread worker = new Thread(() -> {
            try {
                String token = SpaceApi.tokenForStreaming();
                if (token.isEmpty()) return;
                HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(Backend.SERVER + "/emotes/play"))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(8));
                request = body == null ? request.DELETE() : request.POST(HttpRequest.BodyPublishers.ofString(body));
                SpaceApi.client().send(request.build(), HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) {
                // An emote nobody else saw is not worth an error
            }
        }, "space-client-emote");
        worker.setDaemon(true);
        worker.start();
    }

    /** Called every client tick. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            mine = null;
            others.clear();
            cameraBefore = null;
            return;
        }

        Play p = mine;
        if (p != null) {
            float t = (System.currentTimeMillis() - p.startedAt) / 1000f;
            boolean over = !p.def.loop && t >= p.def.duration;
            // Walking, jumping or hitting ends it: an emote is something you
            // stand still for
            var o = mc.options;
            boolean moving = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown()
                    || o.keyJump.isDown() || o.keyAttack.isDown() || o.keyUse.isDown();
            if (over || (moving && t > 0.25f)) stop();
        }

        long now = System.currentTimeMillis();
        if (now >= nextList && Backend.up()) {
            nextList = now + 10 * 60_000L;
            fetchList();
        }
        if (now >= nextPoll && !polling) {
            nextPoll = now + 1200;
            poll(mc);
        }
    }

    private static void fetchList() {
        Thread worker = new Thread(() -> {
            try {
                HttpResponse<String> answer = SpaceApi.client().send(
                        HttpRequest.newBuilder(URI.create(Backend.SERVER + "/emotes/list"))
                                .timeout(Duration.ofSeconds(10)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (answer.statusCode() != 200) return;
                JsonObject body = JsonParser.parseString(answer.body()).getAsJsonObject();
                for (JsonElement e : body.getAsJsonArray("emotes")) {
                    EmoteDef def = EmoteDef.parse(e.getAsJsonObject(), "server");
                    // A built-in or local one of the same id wins over the server's
                    if (def != null && !all.containsKey(def.id)) all.put(def.id, def);
                    else if (def != null && "server".equals(all.get(def.id).origin)) all.put(def.id, def);
                }
            } catch (Exception ignored) { }
        }, "space-client-emote-list");
        worker.setDaemon(true);
        worker.start();
    }

    /** Asks which of the Space Client players in view are mid-emote. */
    private static void poll(Minecraft mc) {
        if (!Backend.up()) return;
        Map<String, UUID> wanted = new LinkedHashMap<>();
        for (Player player : mc.level.players()) {
            if (player == mc.player) continue;
            if (player.distanceToSqr(mc.player) > 64 * 64) continue;
            UUID uuid = player.getUUID();
            if (!Presence.hasBadge(uuid)) continue;
            wanted.put(uuid.toString().replace("-", ""), uuid);
            if (wanted.size() >= 40) break;
        }
        if (wanted.isEmpty()) { others.clear(); return; }

        polling = true;
        Thread worker = new Thread(() -> {
            try {
                String query = String.join(",", wanted.keySet());
                HttpResponse<String> answer = SpaceApi.client().send(
                        HttpRequest.newBuilder(URI.create(Backend.SERVER + "/emotes/active?uuids=" + query))
                                .timeout(Duration.ofSeconds(6)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (answer.statusCode() != 200) return;
                JsonObject body = JsonParser.parseString(answer.body()).getAsJsonObject();
                long serverNow = body.get("now").getAsLong();
                long localNow = System.currentTimeMillis();
                Map<UUID, Play> fresh = new java.util.HashMap<>();
                for (JsonElement e : body.getAsJsonArray("plays")) {
                    JsonObject play = e.getAsJsonObject();
                    UUID uuid = wanted.get(play.get("uuid").getAsString());
                    EmoteDef def = all.get(play.get("emote").getAsString());
                    if (uuid == null) continue;
                    if (def == null) { nextList = 0; continue; }   // a custom one this client lacks
                    long started = localNow - (serverNow - play.get("at").getAsLong());
                    Play before = others.get(uuid);
                    // Kept as it was when it is the same play, so it does not jitter
                    if (before != null && before.def == def && Math.abs(before.startedAt - started) < 600) {
                        fresh.put(uuid, before);
                    } else {
                        fresh.put(uuid, new Play(def, started));
                        announce(uuid, def);
                    }
                }
                others.keySet().retainAll(fresh.keySet());
                others.putAll(fresh);
            } catch (Exception ignored) {
            } finally {
                polling = false;
            }
        }, "space-client-emote-poll");
        worker.setDaemon(true);
        worker.start();
    }

    /** A notice when a friend nearby starts one. */
    private static void announce(UUID uuid, EmoteDef def) {
        String plain = uuid.toString().replace("-", "");
        for (var friend : gg.spaceclient.net.Friends.friends()) {
            if (friend.uuid().replace("-", "").equalsIgnoreCase(plain)) {
                gg.spaceclient.render.Notifications.show(gg.spaceclient.render.Notifications.Kind.EMOTE,
                        friend.name(), "macht " + def.name);
                return;
            }
        }
    }

    // ---------------------------------------------------------------- the pose

    /** Puts the emote's pose on a player model, if that player is playing one. Render thread. */
    public static void apply(PlayerModel model, AvatarRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Play play;
        if (mc.player != null && state.id == mc.player.getId()) {
            play = mine;
        } else {
            if (others.isEmpty()) return;
            Entity entity = mc.level.getEntity(state.id);
            if (entity == null) return;
            play = others.get(entity.getUUID());
        }
        if (play == null) return;

        float t = (System.currentTimeMillis() - play.startedAt) / 1000f;
        EmoteDef def = play.def;
        if (t < 0f || (!def.loop && t > def.duration)) return;

        // In over the first fifth of a second, out over the last
        float weight = Math.min(1f, t / 0.2f);
        if (!def.loop) weight = Math.min(weight, Math.max(0f, (def.duration - t) / 0.2f));

        ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (int i = 0; i < parts.length; i++) {
            float[] target = def.sample(i, t);
            if (target == null) continue;
            ModelPart part = parts[i];
            part.xRot += (target[0] - part.xRot) * weight;
            part.yRot += (target[1] - part.yRot) * weight;
            part.zRot += (target[2] - part.zRot) * weight;
        }
    }
}
