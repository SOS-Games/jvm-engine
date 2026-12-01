package io.github.sosgames.engine.gl;

/** Ring the {@code gl.timers} command reads. */
public final class GlProbe {
    private static volatile GpuTimerRing ring;

    private GlProbe() {
    }

    public static void bind(GpuTimerRing ring) {
        GlProbe.ring = ring;
    }

    public static GpuTimerRing ring() {
        return ring;
    }
}
