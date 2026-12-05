package io.github.sosgames.engine.gl;

import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GpuTimerRingTest {
    @AfterEach
    void unbind() {
        GlProbe.bind(null);
    }

    @Test
    void fullRingDoesNotBlockAndPollKeepsBeginOrder() {
        GpuTimerRing ring = new GpuTimerRing(2);
        assertEquals(0, ring.tryBegin("a"));
        assertEquals(1, ring.tryBegin("b"));
        assertEquals(-1, ring.tryBegin("c"));
        assertEquals(2, ring.occupied());

        ring.complete(1, 20L);
        long[] earlyNanos = new long[2];
        String[] earlyLabels = new String[2];
        assertEquals(0, ring.poll(earlyNanos, earlyLabels));
        assertEquals(2, ring.occupied());

        ring.complete(0, 10L);
        long[] nanos = new long[2];
        String[] labels = new String[2];
        assertEquals(2, ring.poll(nanos, labels));
        assertEquals(10L, nanos[0]);
        assertEquals("a", labels[0]);
        assertEquals(20L, nanos[1]);
        assertEquals("b", labels[1]);
        assertEquals(0, ring.occupied());

        assertEquals(0, ring.tryBegin("c"));
        assertEquals(1, ring.capacity() == 2 ? ring.tryBegin("d") : -1);
        assertEquals(-1, ring.tryBegin("e"));
    }

    @Test
    void timerPollDoesNotWaitForTheGpu() {
        ManualBackend backend = new ManualBackend(1);
        GpuTimer timer = new GpuTimer(1, backend);
        assertEquals(0, timer.tryBegin("shadow"));
        assertEquals(0, timer.end(0));
        assertTrue(backend.begun[0]);
        assertTrue(backend.ended[0]);
        assertEquals(0, timer.poll());
        assertEquals(-1, timer.tryBegin("main"));

        backend.ready[0] = true;
        backend.nanos[0] = 42L;
        assertEquals(1, timer.poll());
        long[] nanos = new long[1];
        String[] labels = new String[1];
        assertEquals(1, timer.ring().poll(nanos, labels));
        assertEquals(42L, nanos[0]);
        assertEquals("shadow", labels[0]);
        assertEquals(0, timer.tryBegin("main"));
    }

    @Test
    void severalIntervalsStayOpenUntilEachEnd() {
        ManualBackend backend = new ManualBackend(3);
        GpuTimer timer = new GpuTimer(3, backend);
        int sky = timer.tryBegin("sky");
        int opaque = timer.tryBegin("opaque");
        assertEquals(0, sky);
        assertEquals(1, opaque);
        assertEquals(1, timer.end(opaque));
        assertEquals(0, timer.end(sky));
        backend.ready[sky] = true;
        backend.ready[opaque] = true;
        backend.nanos[sky] = 3L;
        backend.nanos[opaque] = 8L;
        assertEquals(2, timer.poll());
        long[] nanos = new long[2];
        String[] labels = new String[2];
        assertEquals(2, timer.ring().poll(nanos, labels));
        assertEquals("sky", labels[0]);
        assertEquals(3L, nanos[0]);
        assertEquals("opaque", labels[1]);
        assertEquals(8L, nanos[1]);
    }

    @Test
    void expireDropsAStuckSlotWithoutStoringNanos() {
        ManualBackend backend = new ManualBackend(2);
        GpuTimer timer = new GpuTimer(2, backend);
        timer.frame(0);
        int stuck = timer.tryBegin("stuck");
        timer.end(stuck);
        int later = timer.tryBegin("later");
        timer.end(later);
        backend.ready[later] = true;
        backend.nanos[later] = 9L;
        backend.failRead[stuck] = true;
        assertEquals(1, timer.poll());
        timer.frame(8);
        assertEquals(1, timer.expire(8));
        assertEquals(1, timer.ring().dropped());
        assertEquals(1, timer.ring().readyCount());
        assertEquals("later", timer.ring().readyLabel(0));
        assertEquals(9L, timer.ring().readyNanos(0));
        long[] nanos = new long[1];
        String[] labels = new String[1];
        assertEquals(1, timer.ring().poll(nanos, labels));
        assertEquals("later", labels[0]);
        assertEquals(9L, nanos[0]);
    }

    @Test
    void timersCommandSnapshotsReadySamplesWithoutConsumingThem() {
        GpuTimerRing ring = new GpuTimerRing(2);
        ring.tryBegin("opaque");
        ring.complete(0, 7L);
        GlProbe.bind(ring);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[]{"gl.timers"}, new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        Json.Obj data = ((Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim())).obj("data");
        assertTrue(data.bool("bound"));
        assertEquals(2L, data.lng("capacity"));
        assertEquals(1L, data.lng("occupied"));
        assertEquals(1L, data.lng("ready"));
        assertEquals(0L, data.lng("dropped"));
        Json.Obj sample = (Json.Obj) data.arr("samples").get(0);
        assertEquals("opaque", sample.str("label"));
        assertEquals(7L, sample.lng("nanos"));
        assertEquals(1, ring.occupied());
        assertEquals(1, ring.readyCount());
    }

    @Test
    void stateCacheSkipsRedundantBinds() {
        GlStateCache cache = new GlStateCache(2);
        assertTrue(cache.bindProgram(3));
        assertFalse(cache.bindProgram(3));
        assertTrue(cache.bindTexture(1, 9));
        assertTrue(cache.setDepthTest(false));
        assertFalse(cache.setDepthTest(false));
        cache.reset();
        assertTrue(cache.bindProgram(3));
        assertEquals(1, cache.issued());
    }

    private static final class ManualBackend implements GpuQueryBackend {
        final boolean[] begun;
        final boolean[] ended;
        final boolean[] ready;
        final boolean[] failRead;
        final long[] nanos;

        ManualBackend(int slots) {
            begun = new boolean[slots];
            ended = new boolean[slots];
            ready = new boolean[slots];
            failRead = new boolean[slots];
            nanos = new long[slots];
        }

        @Override
        public void begin(int slot) {
            begun[slot] = true;
        }

        @Override
        public void end(int slot) {
            ended[slot] = true;
        }

        @Override
        public boolean available(int slot) {
            return ready[slot];
        }

        @Override
        public long nanos(int slot) {
            if (failRead[slot]) {
                throw new AssertionError("stuck slot was read");
            }
            return nanos[slot];
        }
    }
}
