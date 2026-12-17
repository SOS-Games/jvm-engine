package io.github.sosgames.engine.threed;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Matrices captured from libGDX PerspectiveCamera at fov 50 for the two
 * aspect/far pairs the game uses. The engine perspective must match
 * them float for float.
 */
class ReversedZProjectionTest {
    private static final float[] PROJ_A = {
        1.2062851f, 0f, 0f, 0f,
        0f, 2.144507f, 0f, 0f,
        0f, 0f, -1.00025f, -1f,
        0f, 0f, -2.00025f, 0f};
    private static final float[] PROJ_B = {
        1.6083802f, 0f, 0f, 0f,
        0f, 2.144507f, 0f, 0f,
        0f, 0f, -1.0005001f, -1f,
        0f, 0f, -2.0005002f, 0f};

    @Test
    void perspectiveMatchesCapturedLibgdxMatrices() {
        float[] out = new float[16];
        ReversedZProjection.perspective(50f, 1920f / 1080f, 1f, 8000f, out);
        assertArrayEquals(PROJ_A, out, 0f);
        ReversedZProjection.perspective(50f, 4f / 3f, 1f, 4000f, out);
        assertArrayEquals(PROJ_B, out, 0f);
    }

    @Test
    void reversedZClipRewritesOnlyTheDepthRow() {
        float[] out = new float[16];
        ReversedZProjection.perspectiveReversedZ(50f, 1920f / 1080f, 1f, 8000f, true, out);
        assertEquals(1f / 7999f, out[10], 0f);
        assertEquals(8000f / 7999f, out[14], 0f);
        float[] expected = PROJ_A.clone();
        expected[10] = 1f / 7999f;
        expected[14] = 8000f / 7999f;
        assertArrayEquals(expected, out, 0f);
    }

    @Test
    void reversedZFallbackNegatesTheDepthRow() {
        float[] out = PROJ_A.clone();
        ReversedZProjection.applyReversedZ(out, 1f, 8000f, false);
        assertEquals(1.00025f, out[10], 0f);
        assertEquals(2.00025f, out[14], 0f);
    }

    @Test
    void reversedZClampsDegenerateNearFar() {
        float[] out = new float[16];
        ReversedZProjection.perspectiveReversedZ(50f, 1f, 0f, 0f, true, out);
        float n = 1e-4f;
        float f = n + 1f;
        assertEquals(n / (f - n), out[10], 0f);
        assertEquals((f * n) / (f - n), out[14], 0f);
    }
}
