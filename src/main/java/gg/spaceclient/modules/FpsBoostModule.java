package gg.spaceclient.modules;

import gg.spaceclient.module.Module;
import gg.spaceclient.setting.BooleanSetting;
import gg.spaceclient.setting.IntSetting;
import gg.spaceclient.setting.SettingGroup;

import gg.spaceclient.render.CullReport;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;

/**
 * Stops the game drawing things nobody can read anyway.
 *
 * Deliberately not a render distance slider with a different label. Turning
 * chunks off is a trade - you see less world and you get frames back - and
 * anyone who wants that trade already has the option. What this does instead
 * is find work the game does whose result was never worth anything: a name tag
 * eighty blocks away that is two pixels tall, or four hundred dropped items in
 * a pile where the ones at the back are entirely behind the ones at the front.
 *
 * <h2>Where the frames actually are</h2>
 *
 * On a crowded server the cost is rarely the terrain. It is entities, and
 * mostly two kinds. Dropped items are the worst offender because each one is a
 * separate model with its own pose, and because they arrive in hundreds at
 * once when somebody dies. Name tags are the second, because each is a piece
 * of text laid out and drawn in world space, and a busy spawn has one per
 * player whether or not you can make out a single letter.
 *
 * Neither of those is a quality setting. A tag you cannot read and an item
 * hidden behind another item are not things you lose.
 */
public class FpsBoostModule extends Module {

    // --- dropped items ---

    private final BooleanSetting cullItems = new BooleanSetting(
            "cull_items", "Cull far items",
            "Stop drawing dropped items past a distance", true);

    private final IntSetting itemDistance = new IntSetting(
            "item_distance", "Item distance",
            "How far away dropped items stop being drawn, in blocks", 40, 8, 128);

    /**
     * A ceiling on how many dropped items are drawn at once.
     *
     * The one that matters after a death. Past a few dozen the pile is a solid
     * mass and every further item is drawn entirely behind another one - the
     * frames go and nothing appears on screen for them.
     */
    private final BooleanSetting capItems = new BooleanSetting(
            "cap_items", "Limit item count",
            "Draw only so many dropped items per frame", true);

    private final IntSetting itemBudget = new IntSetting(
            "item_budget", "Item budget",
            "How many dropped items may be drawn in one frame", 96, 16, 512);

    // --- name tags ---

    private final BooleanSetting cullTags = new BooleanSetting(
            "cull_tags", "Cull far name tags",
            "Stop drawing name tags that are too small to read", false);

    private final IntSetting tagDistance = new IntSetting(
            "tag_distance", "Tag distance",
            "How far away name tags stop being drawn, in blocks", 32, 8, 64);

    // --- small things ---

    private final BooleanSetting cullSmall = new BooleanSetting(
            "cull_small", "Cull far orbs and arrows",
            "Stop drawing experience orbs and arrows past a distance", true);

    private final IntSetting smallDistance = new IntSetting(
            "small_distance", "Orb and arrow distance",
            "How far away orbs and arrows stop being drawn, in blocks", 48, 8, 128);

    public FpsBoostModule() {
        super("fpsboost", "FPS Boost",
                "Skips drawing work whose result nobody could see", true);
        instance = this;
        addGroups(
                SettingGroup.of("Dropped items", "The heaviest thing on a busy server",
                        cullItems, itemDistance, capItems, itemBudget),
                SettingGroup.of("Orbs and arrows", "Tiny, many, and gone from sight long before the game stops drawing them",
                        cullSmall, smallDistance),
                SettingGroup.of("Name tags", "Text too small to read still costs the same",
                        cullTags, tagDistance)
        );
    }

    // --- what is drawn ---

    /** Set once, by the constructor: asked for every entity in every frame. */
    private static FpsBoostModule instance;

    /** Two blocks to a ring; the last one takes everything further out. */
    private static final int RINGS = 64;
    private final int[] seen = new int[RINGS];

    /** The ring the budget runs out in, and how many items of that ring still fit. */
    private int lastRing = RINGS;
    private int roomInLastRing = 0;
    private int usedInLastRing = 0;

    /**
     * Whether an entity is worth drawing, seen from the camera.
     *
     * Called before the game does any work on it - see EntityCullMixin.
     */
    public static boolean draws(Entity entity, double camX, double camY, double camZ) {
        FpsBoostModule boost = instance;
        if (boost == null || !boost.isEnabled()) return true;
        if (entity instanceof ItemEntity) {
            boolean draw = boost.allowItem(entity.distanceToSqr(camX, camY, camZ));
            if (draw) CullReport.keptItem(); else CullReport.culledItem();
            return draw;
        }
        if (boost.cullSmall.get() && (entity instanceof ExperienceOrb || entity instanceof AbstractArrow)) {
            double limit = boost.smallDistance.get();
            return entity.distanceToSqr(camX, camY, camZ) <= limit * limit;
        }
        return true;
    }

    /**
     * Distance first, then the budget, spent on the nearest items.
     *
     * The game hands entities over in no useful order, so which ones are the
     * nearest is taken from the frame before: how many items lay in each ring
     * around the camera. Every ring up to the one where the budget runs out is
     * drawn whole, and that last one for as long as there is room.
     */
    private boolean allowItem(double distanceSq) {
        double distance = Math.sqrt(distanceSq);
        if (cullItems.get() && distance > itemDistance.get()) return false;
        if (!capItems.get()) return true;

        int ring = Math.min(RINGS - 1, (int) (distance / 2));
        seen[ring]++;
        if (ring < lastRing) return true;
        return ring == lastRing && usedInLastRing++ < roomInLastRing;
    }

    /** Once a frame, after the world's entities: works out the next frame's budget. */
    public static void frameDone() {
        FpsBoostModule boost = instance;
        if (boost == null || !boost.isEnabled()) return;
        boost.share(boost.itemBudget.get());
    }

    private void share(int budget) {
        lastRing = RINGS;
        roomInLastRing = 0;
        usedInLastRing = 0;
        int left = budget;
        for (int ring = 0; ring < RINGS; ring++) {
            if (seen[ring] > left && lastRing == RINGS) {
                lastRing = ring;
                roomInLastRing = left;
            }
            left -= seen[ring];
            seen[ring] = 0;
        }
    }

    /** Whether a name tag at this distance is worth laying out. */
    public boolean allowNameTag(double distanceSquared) {
        if (!isEnabled() || !cullTags.get()) return true;

        double limit = tagDistance.get();
        return distanceSquared <= limit * limit;
    }

    /**
     * The module was off for everybody until 1.79.0, so a saved "off" says
     * nothing about what the player wants. It is switched on once; name tags
     * keep their distance unless somebody had the module running.
     */
    @Override
    public void load(com.google.gson.JsonObject json) {
        super.load(json);
        if (json.has("offered")) return;
        if (!isEnabled()) {
            cullTags.set(false);
            setEnabled(true);
        }
    }

    @Override
    public void save(com.google.gson.JsonObject json) {
        super.save(json);
        json.addProperty("offered", true);
    }

    /** What the module is currently doing, for the diagnostics screen. */
    public String status() {
        if (!isEnabled()) return "off";

        StringBuilder out = new StringBuilder();
        if (cullItems.get()) out.append("items past ").append(itemDistance.get()).append("m");
        if (capItems.get()) {
            if (out.length() > 0) out.append(", ");
            out.append("max ").append(itemBudget.get()).append(" items");
        }
        if (cullTags.get()) {
            if (out.length() > 0) out.append(", ");
            out.append("tags past ").append(tagDistance.get()).append("m");
        }
        return out.length() == 0 ? "nothing enabled" : out.toString();
    }
}
