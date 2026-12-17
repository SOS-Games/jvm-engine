package io.github.sosgames.engine.threed;

/** Selector and cell light count the {@code lights.stats} command reads. */
public final class LightProbe {
    private static volatile LightSelector selector;
    private static volatile int cellLights;

    private LightProbe() {
    }

    public static void bind(LightSelector selector) {
        LightProbe.selector = selector;
    }

    public static LightSelector selector() {
        return selector;
    }

    public static void setCellLights(int count) {
        cellLights = count;
    }

    public static int cellLights() {
        return cellLights;
    }
}
