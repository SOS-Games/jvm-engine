package io.github.sosgames.engine.core;

/**
 * Accumulates frame time and runs a fixed tick. The accumulator is a double so
 * the step does not drift. A stall past {@code maxSteps} drops the leftover
 * instead of spiraling.
 */
public final class FixedStepLoop {
    private final double step;
    private final int maxSteps;
    private double accumulator;

    public FixedStepLoop(float stepSeconds, int maxSteps) {
        if (!(stepSeconds > 0f) || Float.isNaN(stepSeconds)) {
            throw new IllegalArgumentException("step must be > 0");
        }
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps must be >= 1");
        }
        this.step = stepSeconds;
        this.maxSteps = maxSteps;
    }

    public float stepSeconds() {
        return (float) step;
    }

    public int maxSteps() {
        return maxSteps;
    }

    /**
     * @param frameSeconds elapsed time since the previous frame; negatives and NaN count as zero
     * @return interpolation alpha in {@code [0, 1)}
     */
    public float advance(float frameSeconds, Tick tick) {
        if (tick == null) {
            throw new IllegalArgumentException("tick");
        }
        double frame = frameSeconds;
        if (Double.isNaN(frame) || frame < 0d) {
            frame = 0d;
        }
        accumulator += frame;
        int steps = 0;
        while (accumulator >= step && steps < maxSteps) {
            tick.tick((float) step);
            accumulator -= step;
            steps++;
        }
        if (accumulator >= step) {
            accumulator = 0d;
        }
        return (float) (accumulator / step);
    }

    @FunctionalInterface
    public interface Tick {
        void tick(float stepSeconds);
    }
}
