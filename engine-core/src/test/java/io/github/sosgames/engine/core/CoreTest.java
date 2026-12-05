package io.github.sosgames.engine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTest {
    @Test
    void fixedStepRunsWholeTicksAndReturnsAlpha() {
        FixedStepLoop loop = new FixedStepLoop(0.25f, 8);
        int[] ticks = {0};
        float alpha = loop.advance(0.40f, dt -> {
            assertEquals(0.25f, dt);
            ticks[0]++;
        });
        assertEquals(1, ticks[0]);
        assertEquals(0.15f / 0.25f, alpha, 1e-5f);
    }

    @Test
    void fixedStepDropsASpiral() {
        FixedStepLoop loop = new FixedStepLoop(0.25f, 2);
        int[] ticks = {0};
        float alpha = loop.advance(1f, dt -> ticks[0]++);
        assertEquals(2, ticks[0]);
        assertEquals(0f, alpha);
        float next = loop.advance(0.25f, dt -> ticks[0]++);
        assertEquals(3, ticks[0]);
        assertEquals(0f, next);
    }

    @Test
    void fixedStepRejectsBadSetup() {
        assertThrows(IllegalArgumentException.class, () -> new FixedStepLoop(0f, 1));
        assertThrows(IllegalArgumentException.class, () -> new FixedStepLoop(0.1f, 0));
    }

    @Test
    void profilerTotalsNestedSections() {
        SectionProfiler profiler = new SectionProfiler();
        profiler.begin("frame");
        profiler.begin("frame");
        profiler.end();
        profiler.end();
        assertEquals(1, profiler.size());
        assertEquals("frame", profiler.name(0));
        assertEquals(2, profiler.calls(0));
        assertTrue(profiler.nanos(0) >= 0L);
        assertThrows(IllegalStateException.class, profiler::end);
    }

    @Test
    void recordAddsASpanThatWasAlreadyTimed() {
        SectionProfiler profiler = new SectionProfiler();
        profiler.record("load.cook", 40L);
        profiler.record("load.cook", 15L);
        assertEquals(1, profiler.size());
        assertEquals(2, profiler.calls(0));
        assertEquals(55L, profiler.nanos(0));
        profiler.record(0, 5L);
        assertEquals(60L, profiler.nanos(0));
        assertEquals(3, profiler.calls(0));
        assertThrows(IllegalArgumentException.class, () -> profiler.record("load.cook", -1L));
    }

    @Test
    void debugVarsReadAndRejectReadOnlyWrites() {
        DebugVars vars = new DebugVars();
        String[] box = {"a"};
        vars.register("label", () -> box[0], value -> box[0] = value);
        vars.register("ticks", () -> "3", null);
        vars.set("label", "b");
        assertEquals("b", vars.get("label"));
        assertEquals("3", vars.get("ticks"));
        assertThrows(IllegalStateException.class, () -> vars.set("ticks", "4"));
    }
}
