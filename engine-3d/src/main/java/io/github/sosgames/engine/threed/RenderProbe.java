package io.github.sosgames.engine.threed;

/** Pipeline the {@code render.passes} command reads. */
public final class RenderProbe {
    private static volatile RenderPipeline pipeline;

    private RenderProbe() {
    }

    public static void bind(RenderPipeline pipeline) {
        RenderProbe.pipeline = pipeline;
    }

    public static RenderPipeline pipeline() {
        return pipeline;
    }
}
