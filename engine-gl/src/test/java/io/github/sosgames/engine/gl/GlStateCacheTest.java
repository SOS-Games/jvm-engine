package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlStateCacheTest {
    @Test
    void programAndTextureBindsSkipRepeats() {
        GlStateCache cache = new GlStateCache(2);
        assertTrue(cache.bindProgram(7));
        assertFalse(cache.bindProgram(7));
        assertTrue(cache.bindProgram(8));
        assertTrue(cache.bindTexture(0, 42));
        assertFalse(cache.bindTexture(0, 42));
        assertTrue(cache.bindTexture(1, 42));
        assertEquals(4, cache.issued());
        assertEquals(2, cache.skipped());
    }

    @Test
    void textureUnitOutOfRangeThrows() {
        GlStateCache cache = new GlStateCache(1);
        assertThrows(IndexOutOfBoundsException.class, () -> cache.bindTexture(1, 5));
        assertThrows(IndexOutOfBoundsException.class, () -> cache.bindTexture(-1, 5));
    }

    @Test
    void wrapIsRememberedPerTextureNotPerUnit() {
        GlStateCache cache = new GlStateCache(2);
        assertTrue(cache.setTextureWrap(10, 10497, 10497));
        assertFalse(cache.setTextureWrap(10, 10497, 10497));
        // A different texture has its own GL wrap state, even with the same values.
        assertTrue(cache.setTextureWrap(11, 10497, 10497));
        assertFalse(cache.setTextureWrap(11, 10497, 10497));
        assertTrue(cache.setTextureWrap(10, 33071, 10497));
        assertFalse(cache.setTextureWrap(10, 33071, 10497));
    }

    @Test
    void filterIsRememberedPerTextureAndSeparateFromWrap() {
        GlStateCache cache = new GlStateCache(1);
        assertTrue(cache.setTextureFilter(10, 9729, 9729));
        assertFalse(cache.setTextureFilter(10, 9729, 9729));
        assertTrue(cache.setTextureFilter(11, 9729, 9729));
        assertTrue(cache.setTextureFilter(10, 9728, 9729));
        // Wrap slots for the same texture start unknown.
        assertTrue(cache.setTextureWrap(10, 10497, 10497));
        assertFalse(cache.setTextureWrap(10, 10497, 10497));
    }

    @Test
    void invalidateForgetsStateButKeepsCounters() {
        GlStateCache cache = new GlStateCache(1);
        assertTrue(cache.bindProgram(5));
        assertTrue(cache.bindTexture(0, 9));
        assertTrue(cache.setTextureWrap(9, 10497, 33071));
        cache.invalidate();
        assertTrue(cache.bindProgram(5));
        assertTrue(cache.bindTexture(0, 9));
        assertTrue(cache.setTextureWrap(9, 10497, 33071));
        assertEquals(6, cache.issued());

        cache.reset();
        assertEquals(0, cache.issued());
        assertEquals(0, cache.skipped());
        assertTrue(cache.bindProgram(5));
    }

    @Test
    void forgetTextureMakesARecycledIdIssueAgain() {
        GlStateCache cache = new GlStateCache(1);
        assertTrue(cache.setTextureFilter(9, 9729, 9729));
        assertTrue(cache.setTextureWrap(9, 10497, 10497));
        assertTrue(cache.setTextureWrap(10, 10497, 10497));
        cache.forgetTexture(9);
        assertTrue(cache.setTextureFilter(9, 9729, 9729));
        assertTrue(cache.setTextureWrap(9, 10497, 10497));
        assertFalse(cache.setTextureWrap(10, 10497, 10497));
    }

    @Test
    void invalidateProgramForgetsOnlyTheProgram() {
        GlStateCache cache = new GlStateCache(1);
        assertTrue(cache.bindProgram(5));
        assertFalse(cache.bindProgram(5));
        assertTrue(cache.setTextureWrap(9, 10497, 33071));
        cache.invalidateProgram();
        assertTrue(cache.bindProgram(5));
        assertFalse(cache.setTextureWrap(9, 10497, 33071));
        assertEquals(3, cache.issued());
    }

    @Test
    void manyTexturesStayTrackedAndBadSizesThrow() {
        GlStateCache cache = new GlStateCache(1);
        for (int tex = 1; tex <= 100; tex++) {
            assertTrue(cache.setTextureWrap(tex, 10497, 10497));
        }
        assertFalse(cache.setTextureWrap(57, 10497, 10497));
        assertThrows(IllegalArgumentException.class, () -> new GlStateCache(1, 1));
        assertThrows(IllegalArgumentException.class, () -> new GlStateCache(0));
    }
}
