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
