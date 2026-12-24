package io.github.sosgames.engine.threed;

/** Pipeline the {@code render.passes} command reads, and the step registry {@code render.steps} reads. */
public final class RenderProbe {
    private static volatile RenderPipeline pipeline;
    private static volatile StepRegistry steps;

    private RenderProbe() {
    }

    public static void bind(RenderPipeline pipeline) {
        RenderProbe.pipeline = pipeline;
    }

    public static RenderPipeline pipeline() {
        return pipeline;
    }

    public static void bindSteps(StepRegistry steps) {
        RenderProbe.steps = steps;
    }

    public static StepRegistry steps() {
        return steps;
    }
}
