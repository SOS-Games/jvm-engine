package io.github.sosgames.engine.procgen.dungeon.common;

import java.nio.charset.StandardCharsets;

/**
 * Deterministic seed splitting. Derives independent stream seeds from one run seed so a floor,
 * a sub-generator, or a validation pass gets its own reproducible stream no matter how many
 * random values earlier steps consumed. Mixing is FNV-1a over the UTF-8 stream name followed by
 * the SplitMix64 finalizer; it never uses {@code String.hashCode()}, so values are stable across
 * JVMs and platforms.
 */
public final class SeedStreams {
    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;
    private static final long GOLDEN = 0x9e3779b97f4a7c15L;

    private SeedStreams() {
    }

    public static long deriveSeed(long baseSeed, String streamName) {
        long hash = FNV_OFFSET;
        for (byte b : streamName.getBytes(StandardCharsets.UTF_8)) {
            hash ^= b & 0xffL;
            hash *= FNV_PRIME;
        }
        return mix64(baseSeed + hash);
    }

    public static long deriveSeed(long baseSeed, String streamName, int index) {
        long named = deriveSeed(baseSeed, streamName);
        return mix64(named + GOLDEN * (index + 1L));
    }

    /** A fresh stream for one named purpose on one floor. */
    public static SeededRandom forStream(long runSeed, String streamName, int floorIndex) {
        return new SeededRandom(deriveSeed(runSeed, streamName, floorIndex));
    }

    public static SeededRandom forStream(long runSeed, String streamName) {
        return new SeededRandom(deriveSeed(runSeed, streamName));
    }

    /** SplitMix64 finalizer: a bijective scramble with strong avalanche. */
    static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
