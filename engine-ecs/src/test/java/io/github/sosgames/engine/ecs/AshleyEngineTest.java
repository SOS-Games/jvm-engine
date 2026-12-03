package io.github.sosgames.engine.ecs;

import com.badlogic.ashley.core.Component;
import com.badlogic.ashley.core.ComponentMapper;
import com.badlogic.ashley.core.Engine;
import com.badlogic.ashley.core.Entity;
import com.badlogic.ashley.core.EntityListener;
import com.badlogic.ashley.core.EntityRef;
import com.badlogic.ashley.core.EntitySystem;
import com.badlogic.ashley.core.Family;
import com.badlogic.ashley.core.PooledEngine;
import com.badlogic.ashley.systems.IteratingSystem;
import com.badlogic.ashley.utils.ImmutableArray;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AshleyEngineTest {
    @AfterEach
    void unbind() {
        EcsProbe.bind(null);
    }

    @Test
    void mapperFamiliesAndPrioritizedSystemsRunHeadlessly() {
        Engine engine = new Engine();
        ComponentMapper<Health> health = ComponentMapper.getFor(Health.class);
        Entity entity = engine.createEntity();
        entity.add(new Health(4));
        entity.add(new Tag());
        engine.addEntity(entity);

        assertTrue(health.has(entity));
        assertEquals(4, health.get(entity).hp);
        assertEquals(1, engine.getEntitiesFor(Family.all(Health.class, Tag.class).get()).size());
        assertEquals(0, engine.getEntitiesFor(Family.all(Health.class, Shield.class).get()).size());

        List<String> order = new ArrayList<>();
        CountSystem late = new CountSystem(10, "late", order);
        CountSystem early = new CountSystem(1, "early", order);
        CountSystem sameClass = new CountSystem(1, "same", order);
        engine.addSystem(late);
        engine.addSystem(early);
        engine.addSystem(sameClass);
        engine.addSystem(early);
        late.setProcessing(false);

        assertEquals(3, engine.getSystems().size());
        assertSame(late, engine.getSystem(CountSystem.class));

        engine.update(0.016f);

        assertEquals(List.of("early", "same"), order);
        assertFalse(late.checkProcessing());

        engine.removeSystem(late);
        assertSame(early, engine.getSystem(CountSystem.class));
        order.clear();
        engine.update(0.016f);
        assertEquals(List.of("early", "same"), order);
    }

    @Test
    void generationalRefsSurviveSlotReuseAndInvalidateBeforeListeners() {
        PooledEngine engine = new PooledEngine();
        Entity first = engine.createEntity();
        first.add(new Health(1));
        engine.addEntity(first);
        long stale = first.ref();
        int index = first.getIndex();

        boolean[] staleInsideRemoval = {false};
        engine.addEntityListener(new EntityListener() {
            @Override
            public void entityAdded(Entity entity) {
            }

            @Override
            public void entityRemoved(Entity entity) {
                staleInsideRemoval[0] = engine.resolve(stale) == null;
            }
        });

        engine.removeEntity(first);
        assertTrue(staleInsideRemoval[0]);
        assertNull(engine.resolve(stale));

        Entity second = engine.createEntity();
        second.add(new Health(9));
        engine.addEntity(second);
        assertEquals(index, second.getIndex());
        assertEquals(index, EntityRef.index(second.ref()));
        assertNotEquals(EntityRef.generation(stale), EntityRef.generation(second.ref()));
        assertNull(engine.resolve(stale));
        assertSame(second, engine.resolve(second.ref()));
        assertEquals(9, ComponentMapper.getFor(Health.class).get(second).hp);
    }

    @Test
    void refAssignedDuringUpdateResolvesBeforeTheAddIsVisible() {
        Engine engine = new Engine();
        Spawner spawner = new Spawner();
        engine.addSystem(spawner);
        engine.update(0.016f);

        assertTrue(spawner.resolvedDuringUpdate);
        assertEquals(0, spawner.visibleDuringUpdate);
        assertSame(spawner.spawned, engine.resolve(spawner.ref));
        assertEquals(1, engine.getEntities().size());
        assertEquals(spawner.ref, engine.getEntities().get(0).ref());
    }

    @Test
    void iterationFollowsSlotIndex() {
        Engine engine = new Engine();
        Entity a = engine.createEntity();
        Entity b = engine.createEntity();
        Entity c = engine.createEntity();
        a.add(new Tag());
        b.add(new Tag());
        c.add(new Tag());
        engine.addEntity(a);
        engine.addEntity(b);
        engine.addEntity(c);
        int freed = b.getIndex();
        engine.removeEntity(b);

        ImmutableArray<Entity> left = engine.getEntities();
        assertSame(a, left.get(0));
        assertSame(c, left.get(1));
        ImmutableArray<Entity> tagged = engine.getEntitiesFor(Family.all(Tag.class).get());
        assertSame(a, tagged.get(0));
        assertSame(c, tagged.get(1));

        Entity reused = engine.createEntity();
        reused.add(new Tag());
        engine.addEntity(reused);
        assertEquals(freed, reused.getIndex());
        ImmutableArray<Entity> again = engine.getEntities();
        assertSame(a, again.get(0));
        assertSame(reused, again.get(1));
        assertSame(c, again.get(2));
    }

    @Test
    void viewCountsLiveEngineState() {
        assertThrows(IllegalArgumentException.class, () -> EcsView.of(null));
        Engine engine = new Engine();
        Entity tagged = engine.createEntity();
        tagged.add(new Tag());
        tagged.add(new Health(2));
        engine.addEntity(tagged);
        Entity plain = engine.createEntity();
        plain.add(new Tag());
        engine.addEntity(plain);
        engine.addSystem(new HealthSystem(0));
        engine.getEntitiesFor(Family.all(Tag.class).get());

        EcsView view = EcsView.of(engine);
        assertSame(engine, view.engine());
        assertEquals(2, view.entityCount());
        assertEquals(3, view.componentCount());
        assertEquals(1, view.systemCount());
        assertEquals(2, view.familyCount());

        tagged.remove(Health.class);
        assertEquals(2, view.componentCount());
        engine.removeEntity(plain);
        assertEquals(1, view.entityCount());
        assertEquals(1, view.componentCount());
    }

    @Test
    void commandsReportTheBoundEngineAsJson() {
        PooledEngine engine = new PooledEngine();
        Entity first = engine.createEntity();
        first.add(new Tag());
        first.add(new Health(3));
        engine.addEntity(first);
        Entity second = engine.createEntity();
        second.add(new Tag());
        engine.addEntity(second);
        Entity third = engine.createEntity();
        third.add(new Tag());
        engine.addEntity(third);
        engine.removeEntity(second);

        HealthSystem running = new HealthSystem(8);
        HealthSystem earlier = new HealthSystem(1);
        earlier.setProcessing(false);
        engine.addSystem(running);
        engine.addSystem(earlier);
        EcsProbe.bind(engine);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[]{"ecs.stats"}, new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        Json.Obj stats = ((Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim())).obj("data");
        assertTrue(stats.bool("bound"));
        assertEquals(2L, stats.lng("entities"));
        assertEquals(3L, stats.lng("components"));
        assertEquals(2L, stats.lng("systems"));
        assertEquals(1L, stats.lng("families"));

        Json.Obj systems = command("ecs.systems");
        assertTrue(systems.bool("bound"));
        Json.Arr systemList = systems.arr("systems");
        assertEquals(2, systemList.size());
        Json.Obj firstSystem = (Json.Obj) systemList.get(0);
        Json.Obj secondSystem = (Json.Obj) systemList.get(1);
        assertEquals(HealthSystem.class.getName(), firstSystem.str("class"));
        assertEquals(HealthSystem.class.getName(), secondSystem.str("class"));
        assertEquals(1L, firstSystem.lng("priority"));
        assertFalse(firstSystem.bool("enabled"));
        assertEquals(8L, secondSystem.lng("priority"));
        assertTrue(secondSystem.bool("enabled"));

        Json.Obj entities = command("ecs.entities");
        Json.Arr entityList = entities.arr("entities");
        assertEquals(2, entityList.size());
        Json.Obj low = (Json.Obj) entityList.get(0);
        Json.Obj high = (Json.Obj) entityList.get(1);
        assertEquals(0L, low.lng("index"));
        assertEquals(2L, high.lng("index"));
        assertTrue(low.lng("index") < high.lng("index"));
        assertEquals(EntityRef.toString(first.ref()), low.str("ref"));
        assertEquals((long) EntityRef.generation(first.ref()), low.lng("generation"));
        assertEquals(EntityRef.toString(third.ref()), high.str("ref"));
        assertEquals(2, low.arr("components").size());
        assertEquals(Tag.class.getName(), ((Json.Str) low.arr("components").get(0)).value());
        assertEquals(Health.class.getName(), ((Json.Str) low.arr("components").get(1)).value());
        assertEquals(1, high.arr("components").size());
        assertEquals(Tag.class.getName(), ((Json.Str) high.arr("components").get(0)).value());
    }

    @Test
    void commandsWorkWhenNothingIsBound() {
        Json.Obj stats = command("ecs.stats");
        assertFalse(stats.bool("bound"));
        assertEquals(0L, stats.lng("entities"));
        assertEquals(0L, stats.lng("components"));
        assertEquals(0L, stats.lng("systems"));
        assertEquals(0L, stats.lng("families"));

        Json.Obj systems = command("ecs.systems");
        assertFalse(systems.bool("bound"));
        assertEquals(0, systems.arr("systems").size());

        Json.Obj entities = command("ecs.entities");
        assertFalse(entities.bool("bound"));
        assertEquals(0, entities.arr("entities").size());
    }

    private static Json.Obj command(String line) {
        CommandRegistry registry = HeadlessCli.boot();
        return ((Json.Obj) Json.parse(registry.execute(line).json())).obj("data");
    }

    private static final class Health implements Component {
        final int hp;

        Health(int hp) {
            this.hp = hp;
        }
    }

    private static final class Tag implements Component {
    }

    private static final class Shield implements Component {
    }

    private static final class CountSystem extends EntitySystem {
        private final String label;
        private final List<String> order;

        CountSystem(int priority, String label, List<String> order) {
            super(priority);
            this.label = label;
            this.order = order;
        }

        @Override
        public void update(float deltaTime) {
            order.add(label);
        }
    }

    private static final class HealthSystem extends IteratingSystem {
        HealthSystem(int priority) {
            super(Family.all(Health.class).get(), priority);
        }

        @Override
        protected void processEntity(Entity entity, float deltaTime) {
        }
    }

    private static final class Spawner extends EntitySystem {
        long ref = EntityRef.NONE;
        Entity spawned;
        boolean resolvedDuringUpdate;
        int visibleDuringUpdate = -1;

        @Override
        public void update(float deltaTime) {
            spawned = getEngine().createEntity();
            getEngine().addEntity(spawned);
            ref = spawned.ref();
            resolvedDuringUpdate = getEngine().resolve(ref) == spawned;
            visibleDuringUpdate = getEngine().getEntities().size();
        }
    }
}
