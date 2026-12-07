package gg.spaceclient.session;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import gg.spaceclient.SpaceClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The launcher's instances, and asking the launcher to start one.
 *
 * The game cannot call the launcher, so a start is a small file left in the
 * launcher's folder (launch-requests/), which the launcher picks up within a
 * couple of seconds while it runs - see launch_requests.rs on its side. It
 * starts the instance as the account named in the file, without changing
 * which account the launcher has active.
 */
public final class LauncherInstances {

    /** One instance as the launcher lists it. */
    public record Instance(String id, String name, String mcVersion, String loader, String path) {}

    private LauncherInstances() {}

    public static List<Instance> load() {
        List<Instance> out = new ArrayList<>();
        Path file = LauncherAccounts.configDir().resolve("instances.json");
        if (!Files.exists(file)) return out;
        try {
            JsonArray array = JsonParser.parseString(Files.readString(file)).getAsJsonArray();
            for (JsonElement element : array) {
                JsonObject o = element.getAsJsonObject();
                String loader = get(o, "loader");
                // Bedrock is a different game; the launcher cannot start it as a Java account
                if (loader.equals("bedrock")) continue;
                out.add(new Instance(get(o, "id"), get(o, "name"), get(o, "mc_version"), loader, get(o, "path")));
            }
        } catch (Exception e) {
            SpaceClient.LOGGER.warn("Could not read the launcher's instances: {}", e.getMessage());
        }
        return out;
    }

    /** Whether `instance` is the one this game was started from. */
    public static boolean isThisGame(Instance instance) {
        try {
            Path own = net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
            Path theirs = Path.of(instance.path()).resolve(".minecraft").toAbsolutePath().normalize();
            return own.equals(theirs);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Leaves a start request for the launcher.
     *
     * @return the request file, to see later whether the launcher took it
     */
    public static Path requestStart(Instance instance, LauncherAccount account) throws Exception {
        Path dir = LauncherAccounts.configDir().resolve("launch-requests");
        Files.createDirectories(dir);
        JsonObject json = new JsonObject();
        json.addProperty("instance", instance.id());
        json.addProperty("account", account.uuid());
        json.addProperty("created", System.currentTimeMillis() / 1000L);
        String name = System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 8);
        Path partial = dir.resolve(name + ".partial");
        Path file = dir.resolve(name + ".json");
        // Written beside and moved in, so the launcher never reads half a file
        Files.writeString(partial, json.toString());
        Files.move(partial, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    private static String get(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }
}
