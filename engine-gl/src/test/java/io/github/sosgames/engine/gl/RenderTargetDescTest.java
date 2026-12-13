package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderTargetDescTest {
    @Test
    void rgbaDefaults() {
        RenderTargetDesc desc = RenderTargetDesc.rgba("scene", 1280, 720);
        assertEquals("rgba8", desc.format());
        assertTrue(desc.depth());
        assertFalse(desc.depthTexture());
        assertEquals(1.0, desc.scale());
        assertEquals(1, desc.samples());
        assertEquals(1280, desc.scaledWidth(1280));
        assertEquals(720, desc.scaledHeight(720));
    }

    @Test
    void rgbaFloatUsesFloatColorAndDepthTexture() {
        RenderTargetDesc desc = RenderTargetDesc.rgbaFloat("scene", 512, 512);
        assertEquals("rgba32f", desc.format());
        assertTrue(desc.depth());
        assertTrue(desc.depthTexture());
    }

    @Test
    void scaleCopiesAndRoundsHalfUpWithMinimumOne() {
        RenderTargetDesc desc = RenderTargetDesc.rgba("reflect", 1280, 720).scale(0.5);
        assertEquals(640, desc.scaledWidth(1280));
        assertEquals(360, desc.scaledHeight(720));
        assertEquals(641, desc.scaledWidth(1281));
        RenderTargetDesc tiny = RenderTargetDesc.rgba("tiny", 3, 3).scale(0.1);
        assertEquals(1, tiny.scaledWidth(3));
        assertEquals(1, tiny.scaledHeight(3));
    }

    @Test
    void copyMethodsKeepOtherFields() {
        RenderTargetDesc desc = RenderTargetDesc.rgba("scene", 64, 64)
                .format("rgba32f").depthTexture(true).scale(0.25).samples(4);
        assertEquals("rgba32f", desc.format());
        assertTrue(desc.depthTexture());
        assertEquals(0.25, desc.scale());
        assertEquals(4, desc.samples());
        assertEquals(16, desc.scaledWidth(64));
    }

    @Test
    void badScaleThrows() {
        RenderTargetDesc desc = RenderTargetDesc.rgba("scene", 64, 64);
        assertThrows(IllegalArgumentException.class, () -> desc.scale(0));
        assertThrows(IllegalArgumentException.class, () -> desc.scale(-0.5));
        assertThrows(IllegalArgumentException.class, () -> desc.scale(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> desc.scale(Double.POSITIVE_INFINITY));
    }

    private static final class FakeBackend implements RenderTargetBackend {
        final List<String> calls = new ArrayList<>();
        private int next = 1;

        @Override
        public int create(RenderTargetDesc desc, int width, int height) {
            calls.add("create " + desc.name() + " " + width + "x" + height
                    + " " + desc.format() + " depthTexture=" + desc.depthTexture());
            return next++;
        }

        @Override
        public void dispose(int handle) {
            calls.add("dispose " + handle);
        }
    }

    @Test
    void factoryCreatesAtDescSizeAndResizeRecreatesOnlyOnChange() {
        FakeBackend backend = new FakeBackend();
        RenderTarget target = RenderTargetFactory.create(backend,
                RenderTargetDesc.rgbaFloat("scene", 1280, 720).scale(0.5));
        assertEquals(1280, target.width());
        assertEquals(720, target.height());
        assertEquals(1, target.handle());

        target.resize(1280, 720);
        assertEquals(1, backend.calls.size());

        target.resizeScaled(1280, 720);
        assertEquals(640, target.width());
        assertEquals(360, target.height());
        assertEquals(2, target.handle());

        target.dispose();
        target.dispose();
        assertEquals(List.of(
                "create scene 1280x720 rgba32f depthTexture=true",
                "dispose 1",
                "create scene 640x360 rgba32f depthTexture=true",
                "dispose 2"), backend.calls);
        assertTrue(target.disposed());
        assertThrows(IllegalStateException.class, () -> target.resize(64, 64));
    }

    private static final class FlakyBackend implements RenderTargetBackend {
        final List<String> calls = new ArrayList<>();
        private int creates;
        private boolean failNext;

        @Override
        public int create(RenderTargetDesc desc, int width, int height) {
            creates++;
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("nope");
            }
            calls.add("create " + width + "x" + height);
            return creates;
        }

        @Override
        public void dispose(int handle) {
            calls.add("dispose " + handle);
        }
    }

    @Test
    void failedCreateLeavesTargetRetryableAtOldSize() {
        FlakyBackend backend = new FlakyBackend();
        RenderTarget target = RenderTargetFactory.create(backend,
                RenderTargetDesc.rgba("scene", 100, 100));
        backend.failNext = true;
        assertThrows(IllegalStateException.class, () -> target.resize(640, 360));
        assertEquals(100, target.width());
        assertEquals(-1, target.handle());

        target.resize(640, 360);
        assertEquals(640, target.width());
        assertEquals(360, target.height());
        target.dispose();
        assertEquals(List.of("create 100x100", "dispose 1", "create 640x360", "dispose 3"), backend.calls);
    }

    @Test
    void factoryRejectsNulls() {
        FakeBackend backend = new FakeBackend();
        RenderTargetDesc desc = RenderTargetDesc.rgba("scene", 64, 64);
        assertThrows(NullPointerException.class, () -> RenderTargetFactory.create(null, desc));
        assertThrows(NullPointerException.class, () -> RenderTargetFactory.create(backend, null));
    }
}
