package gg.spaceclient.emote;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One emote: a few keyframes of limb angles, played over a fixed time.
 *
 * <pre>
 * { "id": "wave", "name": "Wave", "duration": 2.0, "loop": false,
 *   "frames": [ { "t": 0.0, "rightArm": [0, 0, 0] },
 *               { "t": 0.3, "rightArm": [-160, 0, -20] }, ... ] }
 * </pre>
 *
 * Angles are degrees, [x, y, z], for head, body, rightArm, leftArm, rightLeg
 * and leftLeg, in the model's own axes (x forward and back, z out to the
 * side). A part no frame mentions is left to the game's own animation, so a
 * wave does not freeze the legs. Between two frames the angle eases; the first
 * and last fifth of a second blend in from and back to the game's own pose.
 */
public final class EmoteDef {

    public static final String[] PARTS = {"head", "body", "rightArm", "leftArm", "rightLeg", "leftLeg"};

    public final String id;
    public final String name;
    public final float duration;
    public final boolean loop;
    /** Where it came from: "built-in", "server" or "local". */
    public final String origin;

    private final float[] times;
    /** [frame][part] = {x, y, z} in radians, or null where the frame leaves the part alone. */
    private final float[][][] angles;
    private final boolean[] usesPart = new boolean[PARTS.length];

    private EmoteDef(String id, String name, float duration, boolean loop, String origin,
                     float[] times, float[][][] angles) {
        this.id = id;
        this.name = name;
        this.duration = duration;
        this.loop = loop;
        this.origin = origin;
        this.times = times;
        this.angles = angles;
        for (float[][] frame : angles) {
            for (int p = 0; p < PARTS.length; p++) if (frame[p] != null) usesPart[p] = true;
        }
    }

    /** Reads one definition; null when it is not one that can be played. */
    public static EmoteDef parse(JsonObject json, String origin) {
        try {
            String id = json.get("id").getAsString().toLowerCase(Locale.ROOT);
            if (!id.matches("[a-z0-9_-]{1,32}")) return null;
            String name = json.has("name") ? json.get("name").getAsString() : id;
            if (name.length() > 24) name = name.substring(0, 24);
            float duration = json.get("duration").getAsFloat();
            if (!(duration > 0f && duration <= 30f)) return null;
            boolean loop = json.has("loop") && json.get("loop").getAsBoolean();

            JsonArray frames = json.getAsJsonArray("frames");
            if (frames == null || frames.isEmpty() || frames.size() > 200) return null;
            List<float[][]> parts = new ArrayList<>();
            List<Float> times = new ArrayList<>();
            for (JsonElement element : frames) {
                JsonObject frame = element.getAsJsonObject();
                float t = frame.get("t").getAsFloat();
                if (t < 0f || t > duration) return null;
                float[][] row = new float[PARTS.length][];
                for (int p = 0; p < PARTS.length; p++) {
                    if (!frame.has(PARTS[p])) continue;
                    JsonArray a = frame.getAsJsonArray(PARTS[p]);
                    if (a.size() != 3) return null;
                    row[p] = new float[]{
                            (float) Math.toRadians(clamp(a.get(0).getAsFloat())),
                            (float) Math.toRadians(clamp(a.get(1).getAsFloat())),
                            (float) Math.toRadians(clamp(a.get(2).getAsFloat()))};
                }
                times.add(t);
                parts.add(row);
            }
            // Frames in time order, whatever order the file had them in
            Integer[] order = new Integer[times.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, (a, b) -> Float.compare(times.get(a), times.get(b)));
            float[] t = new float[order.length];
            float[][][] ang = new float[order.length][][];
            for (int i = 0; i < order.length; i++) { t[i] = times.get(order[i]); ang[i] = parts.get(order[i]); }
            return new EmoteDef(id, name, duration, loop, origin, t, ang);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static float clamp(float degrees) {
        return Math.max(-360f, Math.min(360f, degrees));
    }

    public boolean uses(int part) { return usesPart[part]; }

    /**
     * The angles of one part at a time into the emote, in radians, or null if
     * this emote leaves that part alone. Eased between the frames around it.
     */
    public float[] sample(int part, float time) {
        if (!usesPart[part]) return null;
        float t = loop ? (time % duration) : Math.min(time, duration);

        int before = -1, after = -1;
        for (int i = 0; i < times.length; i++) {
            if (angles[i][part] == null) continue;
            if (times[i] <= t) before = i;
            if (times[i] >= t && after < 0) after = i;
        }
        if (before < 0 && after < 0) return null;
        if (before < 0) return angles[after][part];
        if (after < 0 || after == before) return angles[before][part];

        float span = times[after] - times[before];
        float k = span <= 0f ? 1f : (t - times[before]) / span;
        k = k * k * (3f - 2f * k);   // smoothstep: no snap at either frame
        float[] a = angles[before][part], b = angles[after][part];
        return new float[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }
}
