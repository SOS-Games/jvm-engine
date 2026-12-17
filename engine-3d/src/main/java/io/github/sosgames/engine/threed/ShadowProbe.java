package io.github.sosgames.engine.threed;

/** Shadow feature and last-pass counts the {@code shadows.stats} command reads. */
public final class ShadowProbe {
    private static volatile DirectionalShadowMap shadow;
    private static volatile boolean lastEnabled;
    private static volatile int lastCasters;
    private static volatile int lastTris;

    private ShadowProbe() {
    }

    public static void bind(DirectionalShadowMap shadow) {
        ShadowProbe.shadow = shadow;
    }

    public static DirectionalShadowMap shadow() {
        return shadow;
    }

    /** Records one frame's outcome: pass ran or not, casters drawn, triangles. */
    public static void recordFrame(boolean enabled, int casters, int tris) {
        lastEnabled = enabled;
        lastCasters = casters;
        lastTris = tris;
    }

    public static boolean lastEnabled() {
        return lastEnabled;
    }

    public static int lastCasters() {
        return lastCasters;
    }

    public static int lastTris() {
        return lastTris;
    }
}
