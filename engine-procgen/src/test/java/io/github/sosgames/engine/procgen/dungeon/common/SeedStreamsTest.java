package io.github.sosgames.engine.procgen.dungeon.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class SeedStreamsTest {
    @Test
    void sameInputsGiveTheSameStream() {
        assertEquals(SeedStreams.deriveSeed(42L, "layout"), SeedStreams.deriveSeed(42L, "layout"));
        assertEquals(SeedStreams.deriveSeed(42L, "layout", 3), SeedStreams.deriveSeed(42L, "layout", 3));

        SeededRandom first = SeedStreams.forStream(7L, "subrooms", 2);
        SeededRandom second = SeededRandom.forStream(7L, "subrooms", 2);
        for (int i = 0; i < 5; i++) {
            assertEquals(first.nextInt(1000), second.nextInt(1000));
        }
    }

    @Test
    void namesIndicesAndRunSeedsGiveDistinctStreams() {
        long base = SeedStreams.deriveSeed(42L, "layout");
        assertNotEquals(base, SeedStreams.deriveSeed(42L, "subrooms"));
        assertNotEquals(base, SeedStreams.deriveSeed(43L, "layout"));
        assertNotEquals(SeedStreams.deriveSeed(42L, "layout", 0), SeedStreams.deriveSeed(42L, "layout", 1));
        assertNotEquals(SeedStreams.deriveSeed(42L, "layout", 1), SeedStreams.deriveSeed(42L, "layout", 2));
    }
}
