package io.github.sosgames.engine.ecs;

import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcsWorldTest {
    @AfterEach
    void unbind() {
        EcsProbe.bind(null);
    }

    @Test
    void worldTracksComponentsSystemsAndStaleIds() {
        EcsWorld world = new EcsWorld();
        int[] seen = {0};
        world.addSystem((w, dt) -> w.forEach(Family.all(Tag.class), id -> seen[0]++));
        int a = world.create();
        int b = world.create();
        world.add(a, new Tag());
        world.add(a, new Health(3));
        world.add(b, new Tag());
        assertEquals(2, world.entityCount());
        assertEquals(3, world.componentCount());
        world.update(0.016f);
        assertEquals(2, seen[0]);

        world.destroy(a);
        assertEquals(1, world.entityCount());
        assertEquals(1, world.componentCount());
        assertThrows(IllegalArgumentException.class, () -> world.get(a, Tag.class));
        int reused = world.create();
        assertNull(world.get(reused, Tag.class));
    }

    @Test
    void statsCommandReportsTheBoundWorld() {
        EcsWorld world = new EcsWorld();
        world.create();
        world.add(world.create(), new Tag());
        world.addSystem((w, dt) -> {
        });
        EcsProbe.bind(world);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[]{"ecs.stats"}, new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        Json.Obj data = ((Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim())).obj("data");
        assertTrue(data.bool("bound"));
        assertEquals(2L, data.lng("entities"));
        assertEquals(1L, data.lng("components"));
        assertEquals(1L, data.lng("systems"));
    }

    @Test
    void statsCommandWorksWhenNothingIsBound() {
        CommandRegistry registry = HeadlessCli.boot();
        Json.Obj data = ((Json.Obj) Json.parse(registry.execute("ecs.stats").json())).obj("data");
        assertEquals(false, data.bool("bound"));
        assertEquals(0L, data.lng("entities"));
    }

    @Test
    void familySkipsEntitiesMissingAComponent() {
        EcsWorld world = new EcsWorld();
        int tagged = world.create();
        world.add(tagged, new Tag());
        world.add(world.create(), new Health(1));
        AtomicInteger hits = new AtomicInteger();
        world.forEach(Family.all(Tag.class, Health.class), id -> hits.incrementAndGet());
        assertEquals(0, hits.get());
        world.add(tagged, new Health(2));
        world.forEach(Family.all(Tag.class, Health.class), id -> hits.incrementAndGet());
        assertEquals(1, hits.get());
    }

    private static final class Tag implements Component {
    }

    private record Health(int hp) implements Component {
    }
}
