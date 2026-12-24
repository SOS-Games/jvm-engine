package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GpuPassTimerHostTest {

    private static final class RecordingListener implements GpuPassTimerHost.Listener {
        final List<Boolean> enabled = new ArrayList<>();
        final List<Boolean> water = new ArrayList<>();

        @Override
        public void onGpuMs(int section, float ms) {
        }

        @Override
        public void onGpuWaterFrame(boolean waterFrame) {
            water.add(waterFrame);
        }

        @Override
        public void onEnabled(boolean on) {
            enabled.add(on);
        }
    }

    @Test
    void constructBindsRingAndDisposeUnbinds() {
        GpuPassTimerHost host = new GpuPassTimerHost(new String[] {"a", "b"}, 0, new RecordingListener());
        try {
            assertTrue(GlProbe.ring() != null);
        } finally {
            host.dispose();
        }
        assertNull(GlProbe.ring());
    }

    @Test
    void disabledFrameReportsDisabledAndWaterOff() {
        RecordingListener listener = new RecordingListener();
        GpuPassTimerHost host = new GpuPassTimerHost(new String[] {"a", "b"}, 0, listener);
        try {
            host.beginFrame(false);
            host.begin(0);
            host.end(0);
            host.finishFrame();
            assertEquals(List.of(false), listener.enabled);
            assertEquals(List.of(false), listener.water);
        } finally {
            host.dispose();
        }
    }

    @Test
    void enabledWithoutGlReportsDisabled() {
        // Headless unit env has no GL30 context, so query init fails
        // and the host parks disabled instead of throwing.
        RecordingListener listener = new RecordingListener();
        GpuPassTimerHost host = new GpuPassTimerHost(new String[] {"a", "b"}, 0, listener);
        try {
            host.beginFrame(true);
            assertEquals(List.of(false), listener.enabled);
        } finally {
            host.dispose();
        }
    }

    @Test
    void backendBeforeInitIsNotReady() {
        LwjglTimestampQueries queries = new LwjglTimestampQueries(4);
        assertFalse(queries.ready());
        assertFalse(queries.failed());
        assertFalse(queries.available(0));
        assertFalse(queries.init());
    }

    @Test
    void constructorRejectsBadArgs() {
        RecordingListener listener = new RecordingListener();
        assertThrows(IllegalArgumentException.class,
                () -> new GpuPassTimerHost(new String[0], 0, listener));
        assertThrows(IllegalArgumentException.class,
                () -> new GpuPassTimerHost(new String[] {"a"}, 1, listener));
        assertThrows(NullPointerException.class,
                () -> new GpuPassTimerHost(null, 0, listener));
    }
}
