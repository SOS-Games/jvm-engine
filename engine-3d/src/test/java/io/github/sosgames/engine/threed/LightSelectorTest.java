package io.github.sosgames.engine.threed;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LightSelectorTest {
    private static Light light(float x, float y, float z, float radius) {
        Light l = new Light();
        l.set(x, y, z, 1f, 0.5f, 0.25f, radius, 0.1f, 0.2f, 0.3f);
        return l;
    }

    @Test
    void aabbReachUsesBoxDistance() {
        LightSelector sel = new LightSelector(8);
        Light[] lights = {
            light(0f, 0f, 0f, 10f),       // inside the box
            light(30f, 0f, 0f, 10f),      // 20 from box edge x=10: reach 20, picked
            light(31f, 0f, 0f, 10f),      // 21 from edge: out of reach
            light(0f, 0f, 0f, 0f),        // zero radius never reaches
        };
        boolean changed = sel.select(lights, lights.length, true,
            -10f, -10f, -10f, 10f, 10f, 10f, 0f, 0f, 0f);
        assertTrue(changed);
        assertEquals(2, sel.pickedCount());
        float[] pos = new float[24];
        float[] diff = new float[24];
        float[] atten = new float[32];
        int n = sel.fillArrays(lights, pos, diff, atten);
        assertEquals(2, n);
        // Slot fill order follows the pick slots; first written is a picked light.
        assertEquals(1f, diff[1] * 2f, 1e-6);
    }

    @Test
    void originReachWhenNoBox() {
        LightSelector sel = new LightSelector(8);
        Light[] lights = {
            light(100f, 0f, 0f, 60f),  // 100 away, reach 120: picked
            light(200f, 0f, 0f, 60f),  // out of reach of the origin
        };
        assertTrue(sel.select(lights, 2, 0f, 0f, 0f));
        assertEquals(1, sel.pickedCount());
        assertEquals(0, sel.pickedIndex(0) == 0 || sel.pickedIndex(1) == 0 || sel.pickedIndex(2) == 0 ? 0 : -1);
    }

    @Test
    void capKeepsNearest() {
        LightSelector sel = new LightSelector(2);
        Light[] lights = {
            light(90f, 0f, 0f, 100f),
            light(10f, 0f, 0f, 100f),
            light(50f, 0f, 0f, 100f),
        };
        assertTrue(sel.select(lights, 3, 0f, 0f, 0f));
        assertEquals(2, sel.pickedCount());
        boolean has1 = sel.pickedIndex(0) == 1 || sel.pickedIndex(1) == 1;
        boolean has2 = sel.pickedIndex(0) == 2 || sel.pickedIndex(1) == 2;
        boolean has0 = sel.pickedIndex(0) == 0 || sel.pickedIndex(1) == 0;
        assertTrue(has1);
        assertTrue(has2);
        assertFalse(has0);
    }

    @Test
    void boxRankingUsesCenterDistanceOverRadius() {
        // Box center (0,0,0), cap 1. Both lights inside the box.
        // A: distSq 10000 / r 10 = 1000. B: distSq 40000 / r 100 = 400.
        // OpenMW comparator (lightmanager.cpp:1115) prefers B.
        LightSelector sel = new LightSelector(1);
        Light[] lights = {
            light(100f, 0f, 0f, 10f),
            light(200f, 0f, 0f, 100f),
        };
        assertTrue(sel.select(lights, 2, true, -1000f, -10f, -10f, 1000f, 10f, 10f, 0f, 0f, 0f));
        assertEquals(1, sel.pickedCount());
        assertEquals(1, sel.pickedIndex(0));
    }

    @Test
    void boxRankingPrefersCenterOverArrayOrder() {
        // Cap 1, lights inside the box listed far-first: the one nearer
        // the box center wins even though both tie at box distance 0.
        LightSelector sel = new LightSelector(1);
        Light[] lights = {
            light(900f, 0f, 0f, 100f),
            light(10f, 0f, 0f, 100f),
        };
        assertTrue(sel.select(lights, 2, true, -1000f, -10f, -10f, 1000f, 10f, 10f, 0f, 0f, 0f));
        assertEquals(1, sel.pickedCount());
        assertEquals(1, sel.pickedIndex(0));
    }

    @Test
    void tiesKeepEarlierLight() {
        LightSelector sel = new LightSelector(1);
        Light[] lights = {
            light(10f, 0f, 0f, 100f),
            light(-10f, 0f, 0f, 100f),
        };
        assertTrue(sel.select(lights, 2, 0f, 0f, 0f));
        assertEquals(1, sel.pickedCount());
        assertEquals(0, sel.pickedIndex(0));
    }

    @Test
    void samePickSkipsUploadUntilReset() {
        LightSelector sel = new LightSelector(8);
        Light[] lights = {light(10f, 0f, 0f, 100f)};
        assertTrue(sel.select(lights, 1, 0f, 0f, 0f));
        assertFalse(sel.select(lights, 1, 0f, 0f, 0f));
        assertEquals(1, sel.uploadsSkipped());
        sel.resetPick();
        assertTrue(sel.select(lights, 1, 0f, 0f, 0f));
    }

    @Test
    void fillArraysWritesSlotOrder() {
        LightSelector sel = new LightSelector(8);
        Light[] lights = {light(1f, 2f, 3f, 40f)};
        assertTrue(sel.select(lights, 1, 0f, 0f, 0f));
        float[] pos = new float[24];
        float[] diff = new float[24];
        float[] atten = new float[32];
        assertEquals(1, sel.fillArrays(lights, pos, diff, atten));
        assertEquals(1f, pos[0], 1e-6);
        assertEquals(2f, pos[1], 1e-6);
        assertEquals(3f, pos[2], 1e-6);
        assertEquals(1f, diff[0], 1e-6);
        assertEquals(0.5f, diff[1], 1e-6);
        assertEquals(0.25f, diff[2], 1e-6);
        assertEquals(0.1f, atten[0], 1e-6);
        assertEquals(0.2f, atten[1], 1e-6);
        assertEquals(0.3f, atten[2], 1e-6);
        assertEquals(40f, atten[3], 1e-6);
    }

    @Test
    void statsTrackCallsPicksAndSkips() {
        LightSelector sel = new LightSelector(8);
        Light[] lights = {
            light(10f, 0f, 0f, 100f),
            light(20f, 0f, 0f, 100f),
        };
        sel.select(lights, 2, 0f, 0f, 0f);
        sel.select(lights, 2, 0f, 0f, 0f); // skipped upload
        sel.select(lights, 2, 500f, 0f, 0f); // nothing reaches
        assertEquals(3, sel.calls());
        assertEquals(1, sel.uploadsSkipped());
        assertEquals(4, sel.totalPicked());
        assertEquals(2, sel.maxPicked());
        assertEquals(4.0 / 3.0, sel.averagePicked(), 1e-9);
        sel.resetStats();
        assertEquals(0, sel.calls());
        assertEquals(0.0, sel.averagePicked(), 1e-9);
    }
}
