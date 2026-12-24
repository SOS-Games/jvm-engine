package io.github.sosgames.engine.procgen.dungeon.common;

import java.util.Random;

/** One random stream for a whole dungeon. The seed is chosen by the caller and never replaced. */
public final class SeededRandom {
    private final Random random;

    public SeededRandom(long seed) {
        this.random = new Random(seed);
    }

    /** A stream derived from a run seed, a stream name, and a floor index. See {@link SeedStreams}. */
    public static SeededRandom forStream(long runSeed, String streamName, int floorIndex) {
        return SeedStreams.forStream(runSeed, streamName, floorIndex);
    }

    public int nextInt(int bound) {
        return random.nextInt(bound);
    }

    public int nextInt(int origin, int bound) {
        return random.nextInt(origin, bound);
    }

    public double nextDouble() {
        return random.nextDouble();
    }
}
