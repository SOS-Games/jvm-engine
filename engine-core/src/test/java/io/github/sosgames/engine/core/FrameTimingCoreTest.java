package io.github.sosgames.engine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FrameTimingCoreTest {

    private static FrameTimingCore core() {
        return new FrameTimingCore(new String[] {"update", "render", "frame"}, 2);
    }

    @Test
    void resetWindowSeedsSixtyFps() {
        FrameTimingCore core = core();
        core.resetWindow();
        assertEquals(60f, core.fps(), 0.001f);
        assertEquals(1000f / 60f, core.frameMs(), 0.001f);
        assertEquals(60, core.sampleCount());
        assertEquals(1000f / 60f, core.medianMs(), 0.001f);
        assertEquals(0, core.hitchCount33());
    }

    @Test
    void manualSectionsLandInLastFrame() {
        FrameTimingCore core = core();
        core.beginFrame();
        core.recordSectionNs(0, 2_000_000L);
        core.recordSectionNs(1, 5_000_000L);
        core.recordSectionNs(1, 1_000_000L);
        core.endFrame();
        assertEquals(2.0f, core.sectionMs(0), 0.001f);
        assertEquals(6.0f, core.sectionMs(1), 0.001f);
        assertEquals(2, core.lastSectionCalls(1));
        assertEquals(1, core.fattestIndex());
        assertEquals(6.0f, core.worstSectionMs(1), 0.001f);
        assertEquals(1, core.worstFattestIndex());
        assertEquals(1, core.sampleCount());
    }

    @Test
    void beginFrameResetsAccumulators() {
        FrameTimingCore core = core();
        core.beginFrame();
        core.recordSectionNs(1, 5_000_000L);
        core.endFrame();
        core.beginFrame();
        core.endFrame();
        assertEquals(0f, core.sectionMs(1), 0.001f);
        assertEquals(0, core.lastSectionCalls(1));
        assertEquals(2, core.sampleCount());
    }

    @Test
    void constructorRejectsBadArgs() {
        assertThrows(IllegalArgumentException.class,
                () -> new FrameTimingCore(new String[0], 0));
        assertThrows(IllegalArgumentException.class,
                () -> new FrameTimingCore(new String[] {"frame"}, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new FrameTimingCore(null, 0));
    }
}
