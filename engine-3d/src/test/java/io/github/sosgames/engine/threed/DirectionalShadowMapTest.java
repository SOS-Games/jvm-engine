package io.github.sosgames.engine.threed;

import io.github.sosgames.engine.gl.RenderTarget;
import io.github.sosgames.engine.gl.RenderTargetBackend;
import io.github.sosgames.engine.gl.RenderTargetDesc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirectionalShadowMapTest {
    // Captured from jvm-mw ForwardRenderer.computeShadowCamera (hour 13 sun,
    // half 2500, size 2048, eye distance 9000, near 100, far 21000) with the
    // ground-under-eye center the renderer passes in.
    private static final float[] CAPTURED_COMBINED = {
        4.0E-4f, 0.0f, 0.0f, 0.0f,
        0.0f, 2.4000001E-4f, -7.655503E-5f, 0.0f,
        0.0f, -3.2E-4f, -5.741627E-5f, 0.0f,
        4.4228516f, 23.133791f, 4.0224857f, 1.0f,
    };
    private static final float[] CAPTURED_BIAS = {
        2.0E-4f, 0.0f, 0.0f, 0.0f,
        0.0f, 1.20000004E-4f, -3.8277514E-5f, 0.0f,
        0.0f, -1.6E-4f, -2.8708135E-5f, 0.0f,
        2.7114258f, 12.0668955f, 2.5112429f, 1.0f,
    };

    private static DirectionalShadowMap captured() {
        DirectionalShadowMap sm = new DirectionalShadowMap(2048, 9000f, 100f, 21000f);
        sm.compute(0f, 0.8f, 0.6f, -11056f, 167.47772f, 72418.31f, 2500f);
        return sm;
    }

    @Test
    void matricesMatchCapturedRendererValues() {
        DirectionalShadowMap sm = captured();
        float[] combined = sm.combinedMatrix();
        float[] bias = sm.biasMatrix();
        for (int i = 0; i < 16; i++) {
            assertEquals(CAPTURED_COMBINED[i], combined[i], 1e-3, "combined[" + i + "]");
            assertEquals(CAPTURED_BIAS[i], bias[i], 1e-3, "bias[" + i + "]");
        }
        assertEquals(-11057.129f, sm.centerX(), 1e-2);
        assertEquals(167.29257f, sm.centerY(), 1e-2);
        assertEquals(72418.56f, sm.centerZ(), 1e-2);
        assertEquals(2500f, sm.halfSize(), 1e-6);
    }

    @Test
    void texelSnappingIsStableForSubTexelMoves() {
        DirectionalShadowMap sm = new DirectionalShadowMap(2048, 9000f, 100f, 21000f);
        sm.compute(0f, 0.8f, 0.6f, 1000f, 100f, 2000f, 2500f);
        float x1 = sm.centerX();
        float y1 = sm.centerY();
        float z1 = sm.centerZ();
        // Light right for this sun is +x; half a texel (about 1.2 units) must not move the snap.
        sm.compute(0f, 0.8f, 0.6f, 1000.7f, 100f, 2000f, 2500f);
        assertEquals(x1, sm.centerX(), 1e-4);
        assertEquals(y1, sm.centerY(), 1e-4);
        assertEquals(z1, sm.centerZ(), 1e-4);
        // Three texels along x move the snapped center with it.
        sm.compute(0f, 0.8f, 0.6f, 1000f + 3f * (5000f / 2048f), 100f, 2000f, 2500f);
        org.junit.jupiter.api.Assertions.assertTrue(Math.abs(sm.centerX() - x1) > 5f);
    }

    @Test
    void verticalSunUsesFallbackBasis() {
        DirectionalShadowMap sm = new DirectionalShadowMap(2048, 9000f, 100f, 21000f);
        sm.compute(0f, 1f, 0f, 0f, 0f, 0f, 2500f);
        float[] v = sm.viewMatrix();
        for (float f : v) {
            assertTrue(Float.isFinite(f));
        }
        // Right row and up row stay unit length.
        float rLen = (float) Math.sqrt(v[0] * v[0] + v[4] * v[4] + v[8] * v[8]);
        float uLen = (float) Math.sqrt(v[1] * v[1] + v[5] * v[5] + v[9] * v[9]);
        assertEquals(1f, rLen, 1e-5);
        assertEquals(1f, uLen, 1e-5);
        // Zero direction falls back to straight down-sun too.
        sm.compute(0f, 0f, 0f, 0f, 0f, 0f, 2500f);
        assertEquals(1f, sm.viewMatrix()[1], 1e-6);
    }

    @Test
    void boxTestAroundCenterAndBeyondFar() {
        DirectionalShadowMap sm = captured();
        float cx = sm.centerX();
        float cy = sm.centerY();
        float cz = sm.centerZ();
        // Small box at the snapped center: inside.
        assertTrue(sm.intersectsBox(cx - 10, cy - 10, cz - 10, cx + 10, cy + 10, cz + 10));
        // Box far past the far plane along -sun: outside.
        float bx = cx - 0f * 30000f;
        float by = cy - 0.8f * 30000f;
        float bz = cz - 0.6f * 30000f;
        assertFalse(sm.intersectsBox(bx - 10, by - 10, bz - 10, bx + 10, by + 10, bz + 10));
        // Box 10000 sideways from center: outside the half-size box.
        assertFalse(sm.intersectsBox(cx + 10000f, cy - 10, cz - 10, cx + 10010f, cy + 10, cz + 10));
    }

    private static final class FakeBackend implements RenderTargetBackend {
        int creates;
        int disposes;
        RenderTargetDesc lastDesc;
        boolean fail;

        @Override
        public int create(RenderTargetDesc desc, int width, int height) {
            creates++;
            lastDesc = desc;
            if (fail) {
                throw new RuntimeException("nope");
            }
            return 7;
        }

        @Override
        public void dispose(int handle) {
            disposes++;
        }
    }

    @Test
    void targetIsLazyAndFailureLatches() {
        DirectionalShadowMap sm = new DirectionalShadowMap(2048, 9000f, 100f, 21000f);
        FakeBackend backend = new FakeBackend();
        assertFalse(sm.available());
        assertTrue(sm.ensureTarget(backend));
        assertTrue(sm.available());
        assertNotNull(sm.target());
        assertEquals(2048, backend.lastDesc.width());
        assertEquals(2048, backend.lastDesc.height());
        assertTrue(backend.lastDesc.depthTexture());
        assertTrue(sm.ensureTarget(backend));
        assertEquals(1, backend.creates);
        sm.dispose();
        assertNull(sm.target());
        assertEquals(1, backend.disposes);

        DirectionalShadowMap broken = new DirectionalShadowMap(2048, 9000f, 100f, 21000f);
        FakeBackend failing = new FakeBackend();
        failing.fail = true;
        assertFalse(broken.ensureTarget(failing));
        assertTrue(broken.broken());
        assertFalse(broken.ensureTarget(failing));
        assertEquals(1, failing.creates);
    }

    @Test
    void passStateRunsInOrderAndRestoresClip() {
        DirectionalShadowMap sm = new DirectionalShadowMap(2048, 9000f, 100f, 21000f);
        assertTrue(sm.ensureTarget(new FakeBackend()));
        List<String> calls = new ArrayList<>();
        DirectionalShadowMap.PassState state = new DirectionalShadowMap.PassState() {
            @Override
            public void bindTarget(RenderTarget target, int size) {
                calls.add("bind:" + size + ":" + (target == sm.target()));
            }

            @Override
            public void clipNegativeOneToOne() {
                calls.add("clipNeg");
            }

            @Override
            public void depthPassState() {
                calls.add("depth");
            }

            @Override
            public void clearDepthToOne() {
                calls.add("clear");
            }

            @Override
            public void restoreAfterPass() {
                calls.add("restore");
            }

            @Override
            public void clipZeroToOne() {
                calls.add("clipZero");
            }
        };
        sm.beginPass(state);
        sm.endPass(state);
        assertEquals(List.of("bind:2048:true", "clipNeg", "depth", "clear", "restore", "clipZero"), calls);
    }
}
