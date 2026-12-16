package io.github.sosgames.engine.threed;

import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderPipelineTest {
    @AfterEach
    void unbind() {
        RenderProbe.bind(null);
    }

    @Test
    void passesFilterAndSortWithoutMovingStorage() {
        FlatRenderList list = new FlatRenderList();
        list.ensureCapacity(8);
        int capacity = list.capacity();
        list.submit(1, 10, 1, 0, 5f);
        list.submit(2, 10, 1, 0, 1f);
        list.submit(3, 20, 2, 1, 2f);
        list.submit(4, 10, 1, 0, 1f);
        assertEquals(capacity, list.capacity());

        RenderPipeline pipeline = new RenderPipeline()
                .add(RenderPass.named("opaque")
                        .target("hdr")
                        .shader("gbuffer")
                        .filter(PassFilters.sortKey(0))
                        .ordering(Orderings.FRONT_TO_BACK)
                        .build())
                .add(RenderPass.named("transparent")
                        .target("hdr")
                        .shader("forward")
                        .material(20)
                        .filter(PassFilters.sortKey(1))
                        .ordering(Orderings.BACK_TO_FRONT)
                        .build());

        int[] items = new int[8];
        int[] passIds = new int[8];
        int draws = pipeline.execute(list, items, passIds);
        assertEquals(4, draws);
        assertArrayEquals(new int[]{1, 3, 0, 2}, new int[]{items[0], items[1], items[2], items[3]});
        assertArrayEquals(new int[]{0, 0, 0, 1}, new int[]{passIds[0], passIds[1], passIds[2], passIds[3]});
        assertEquals(1, list.mesh(0));
        assertEquals(3, list.mesh(2));
    }

    @Test
    void selectRecordsCountsForThePassesJson() {
        FlatRenderList list = new FlatRenderList();
        list.submit(1, 10, 1, 0, 3f);
        list.submit(2, 20, 1, 0, 1f);
        list.submit(3, 10, 1, 0, 2f);
        RenderPipeline pipeline = new RenderPipeline()
                .add(RenderPass.named("a").material(10).filter((l, i) -> l.material(i) == 10).build())
                .add(RenderPass.named("b").material(20).filter((l, i) -> l.material(i) == 20).build());
        assertEquals(0, pipeline.selectedCount(0));
        int[] out = new int[3];
        assertEquals(2, pipeline.select(0, list, out));
        assertEquals(2, pipeline.selectedCount(0));
        assertEquals(0, pipeline.selectedCount(1));
        assertEquals(1, pipeline.select(1, list, out));
        Json.Arr passes = pipeline.toJson().arr("passes");
        assertEquals(2L, ((Json.Obj) passes.get(0)).lng("items"));
        assertEquals(1L, ((Json.Obj) passes.get(1)).lng("items"));
    }

    @Test
    void recordedManualDrawsReportAsItems() {
        FlatRenderList list = new FlatRenderList();
        list.submit(1, 10, 1, 0, 3f);
        list.submit(2, 20, 1, 0, 1f);
        RenderPipeline pipeline = new RenderPipeline()
                .add(RenderPass.named("sky").target("hdr").shader("sky").build())
                .add(RenderPass.named("a").material(10).filter((l, i) -> l.material(i) == 10).build());
        assertEquals(0, pipeline.manualCount(0));
        pipeline.recordDraws(0, 7);
        assertEquals(7, pipeline.manualCount(0));
        assertEquals(0, pipeline.manualCount(1));
        int[] out = new int[2];
        assertEquals(1, pipeline.select(1, list, out));
        // A recorded count never overrides a real selection, not even a
        // selection of zero items.
        pipeline.recordDraws(1, 99);
        assertEquals(0, pipeline.select(1, new FlatRenderList(), out));
        Json.Arr passes = pipeline.toJson().arr("passes");
        assertEquals(7L, ((Json.Obj) passes.get(0)).lng("items"));
        assertEquals(0L, ((Json.Obj) passes.get(1)).lng("items"));
        assertThrows(IllegalArgumentException.class, () -> pipeline.recordDraws(2, 1));
        assertThrows(IllegalArgumentException.class, () -> pipeline.recordDraws(-1, 1));
    }

    @Test
    void sortStaysOrderedPastTheInsertionRun() {
        FlatRenderList list = new FlatRenderList();
        int n = 500;
        int seed = 12345;
        for (int i = 0; i < n; i++) {
            seed = seed * 1103515245 + 12345;
            float depth = ((seed >>> 8) & 0xFFFF) / 16f;
            list.submit(i, 0, 0, 0, depth);
        }
        int[] indices = new int[n];
        for (int i = 0; i < n; i++) {
            indices[i] = i;
        }
        Orderings.sort(list, Orderings.FRONT_TO_BACK, indices, n);
        boolean[] seen = new boolean[n];
        for (int i = 0; i < n; i++) {
            assertFalse(seen[indices[i]]);
            seen[indices[i]] = true;
            if (i > 0) {
                assertTrue(Orderings.FRONT_TO_BACK.compare(list, indices[i - 1], indices[i]) <= 0);
            }
        }
    }

    @Test
    void renderPassesCommandReturnsPipelineOrder() {
        RenderPipeline pipeline = new RenderPipeline()
                .add(RenderPass.named("shadow").target("shadowMap").shader("depth").build())
                .add(RenderPass.named("opaque").target("hdr").shader("gbuffer").build());
        RenderProbe.bind(pipeline);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[]{"render.passes"}, new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        Json.Obj data = ((Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim())).obj("data");
        assertTrue(data.bool("bound"));
        assertEquals(2L, data.lng("count"));
        Json.Arr passes = data.arr("passes");
        assertEquals("shadow", ((Json.Obj) passes.get(0)).str("name"));
        assertEquals(0L, ((Json.Obj) passes.get(0)).lng("order"));
        assertEquals("shadowMap", ((Json.Obj) passes.get(0)).str("target"));
        assertEquals("opaque", ((Json.Obj) passes.get(1)).str("name"));
        assertEquals("gbuffer", ((Json.Obj) passes.get(1)).str("shader"));
        assertEquals(-1L, ((Json.Obj) passes.get(1)).lng("material"));
    }

    @Test
    void unboundPassesAndASceneGraphFiller() {
        Json.Obj unbound = ((Json.Obj) Json.parse(HeadlessCli.boot().execute("render.passes").json())).obj("data");
        assertFalse(unbound.bool("bound"));
        assertEquals(0L, unbound.lng("count"));

        FlatRenderList list = new FlatRenderList();
        SceneFiller filler = new SceneFiller(7, 4f);
        filler.submitTo(list);
        assertEquals(1, list.size());
        assertEquals(7, list.mesh(0));
        assertEquals(4f, list.depth(0));
    }

    /** Stand-in for a scene graph that pushes one node. An ECS system would call submit the same way. */
    private static final class SceneFiller {
        final int mesh;
        final float depth;

        SceneFiller(int mesh, float depth) {
            this.mesh = mesh;
            this.depth = depth;
        }

        void submitTo(RenderSubmitter out) {
            out.submit(mesh, 1, 1, 0, depth);
        }
    }
}
