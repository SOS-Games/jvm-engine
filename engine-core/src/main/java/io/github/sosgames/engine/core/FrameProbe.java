package io.github.sosgames.engine.core;

/**
 * Live frame timing core handle for the debug.frame console
 * command. A game binds its core once at startup. Unbound
 * until then: the command reports bound=false with zeros.
 */
public final class FrameProbe {

    private static volatile FrameTimingCore bound;

    private FrameProbe() {
    }

    public static void bind(FrameTimingCore core) {
        bound = core;
    }

    public static FrameTimingCore core() {
        return bound;
    }
}
