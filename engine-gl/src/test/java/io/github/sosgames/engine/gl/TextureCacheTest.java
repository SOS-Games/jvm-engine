package io.github.sosgames.engine.gl;

import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextureCacheTest {
    @AfterEach
    void unbind() {
        TextureProbe.bind(null);
    }

    @Test
    void imageDecodesOnceAndCountsHitsAndMisses() {
        FakeBackend backend = new FakeBackend();
        TextureCache cache = new TextureCache(backend, new GlStateCache(1));
        AtomicInteger calls = new AtomicInteger();
        Supplier<DdsImage> decode = () -> {
            calls.incrementAndGet();
            return image(16);
        };
        DdsImage first = cache.image("a.dds", decode);
        DdsImage second = cache.image("a.dds", decode);
        assertEquals(1, calls.get());
        assertTrue(first == second);
        assertEquals(1, cache.misses());
        assertEquals(1, cache.hits());
        assertTrue(cache.hasImage("a.dds"));
        assertFalse(cache.hasImage("b.dds"));
    }

    @Test
    void missingImageIsCachedWithoutRedecoding() {
        TextureCache cache = new TextureCache(new FakeBackend(), new GlStateCache(1));
        AtomicInteger calls = new AtomicInteger();
        Supplier<DdsImage> decode = () -> {
            calls.incrementAndGet();
            return null;
        };
        assertNull(cache.image("gone.dds", decode));
        assertNull(cache.image("gone.dds", decode));
        assertEquals(1, calls.get());
        assertEquals(0, cache.texture("gone.dds", null));
        assertEquals(0, cache.count());
    }

    @Test
    void textureUploadsOnceAndTracksBytes() {
        FakeBackend backend = new FakeBackend();
        TextureCache cache = new TextureCache(backend, new GlStateCache(1));
        DdsImage img = cache.image("a.dds", () -> image(64));
        int handle = cache.texture("a.dds", img);
        assertEquals(100, handle);
        assertEquals(handle, cache.texture("a.dds", img));
        assertEquals(handle, cache.handle("a.dds"));
        assertEquals(1, backend.uploads);
        assertEquals(1, cache.count());
        assertEquals(64, cache.bytes());
        assertEquals(0, cache.texture("zero.dds", new DdsImage(0, 4, 1, false, 0, 4, 0, 0, 0, 0, List.of())));
        assertEquals(1, backend.uploads);
    }

    @Test
    void disposeForgetsInStateCacheBeforeDeleting() {
        FakeBackend backend = new FakeBackend();
        GlStateCache state = new GlStateCache(1);
        TextureCache cache = new TextureCache(backend, state);
        int handle = cache.texture("a.dds", image(16));
        assertTrue(state.setTextureWrap(handle, 10497, 10497));
        cache.dispose("a.dds");
        assertEquals(List.of(handle), backend.deletes);
        // Forgotten: the recycled id must issue its wrap again.
        assertTrue(state.setTextureWrap(handle, 10497, 10497));
        assertEquals(0, cache.count());
        assertEquals(0, cache.bytes());
        // Idempotent: a second dispose deletes nothing more.
        cache.dispose("a.dds");
        assertEquals(1, backend.deletes.size());
    }

    @Test
    void disposeAllClearsDecodedAndUploaded() {
        FakeBackend backend = new FakeBackend();
        TextureCache cache = new TextureCache(backend, new GlStateCache(1));
        AtomicInteger calls = new AtomicInteger();
        Supplier<DdsImage> decode = () -> {
            calls.incrementAndGet();
            return image(8);
        };
        cache.texture("a.dds", cache.image("a.dds", decode));
        cache.image("b.dds", decode);
        assertEquals(1, cache.count());
        cache.disposeAll();
        assertEquals(1, backend.deletes.size());
        assertEquals(0, cache.count());
        assertFalse(cache.hasImage("a.dds"));
        cache.image("a.dds", decode);
        assertEquals(3, calls.get());
    }

    @Test
    void texturesCommandReportsBoundAndUnbound() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[] {"gl.textures"},
            new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        Json.Obj unbound = ((Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim())).obj("data");
        assertFalse(unbound.bool("bound"));
        assertEquals(0L, unbound.lng("count"));
        assertEquals(0L, unbound.lng("bytes"));

        TextureCache cache = new TextureCache(new FakeBackend(), new GlStateCache(1));
        cache.texture("a.dds", cache.image("a.dds", () -> image(32)));
        cache.image("a.dds", () -> image(32));
        TextureProbe.bind(cache);
        out.reset();
        code = HeadlessCli.run(new String[] {"gl.textures"},
            new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        Json.Obj bound = ((Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim())).obj("data");
        assertTrue(bound.bool("bound"));
        assertEquals(1L, bound.lng("count"));
        assertEquals(32L, bound.lng("bytes"));
        assertEquals(1L, bound.lng("hits"));
        assertEquals(1L, bound.lng("misses"));
    }

    /** A throwing upload keeps the image and retries on the next call. */
    @Test
    void failedUploadRetriesOnNextCall() {
        AtomicInteger attempts = new AtomicInteger();
        TextureBackend flaky = new TextureBackend() {
            @Override
            public int upload(DdsImage image) {
                if (attempts.incrementAndGet() == 1) {
                    throw new IllegalStateException("gl hiccup");
                }
                return 42;
            }

            @Override
            public void delete(int texture) {
            }
        };
        TextureCache cache = new TextureCache(flaky, new GlStateCache(1));
        DdsImage img = image(16);
        assertThrows(IllegalStateException.class, () -> cache.texture("a.dds", img));
        assertEquals(0, cache.handle("a.dds"));
        assertEquals(42, cache.texture("a.dds", img));
        assertEquals(2, attempts.get());
        assertEquals(42, cache.texture("a.dds", img));
        assertEquals(2, attempts.get());
    }

    private static DdsImage image(int dataBytes) {
        ByteBuffer level = ByteBuffer.allocateDirect(dataBytes);
        return new DdsImage(4, 4, 1, false, 0, 4, 0, 0, 0, 0, List.of(level));
    }

    private static final class FakeBackend implements TextureBackend {
        int uploads;
        final List<Integer> deletes = new ArrayList<>();

        @Override
        public int upload(DdsImage image) {
            uploads++;
            return 99 + uploads;
        }

        @Override
        public void delete(int texture) {
            deletes.add(texture);
        }
    }
}
