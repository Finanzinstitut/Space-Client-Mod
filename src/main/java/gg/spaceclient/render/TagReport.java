package gg.spaceclient.render;

/** What the FPS boost's name tag distance has been doing, for the diagnostics page. */
public final class TagReport {
    private static int hidden = 0;
    private static int kept = 0;

    private TagReport() {}

    public static void hidden() { hidden++; }
    public static void kept() { kept++; }

    public static String status() {
        if (hidden == 0 && kept == 0) return "off, or no name tag drawn yet";
        return hidden + " hidden, " + kept + " drawn";
    }
}
