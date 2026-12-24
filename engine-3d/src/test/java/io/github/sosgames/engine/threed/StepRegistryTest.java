package io.github.sosgames.engine.threed;

import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.Json;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepRegistryTest {

    @AfterEach
    void unbindSteps() {
        RenderProbe.bindSteps(null);
    }

    private static StepRegistry registry(String... names) {
        StepRegistry registry = new StepRegistry();
        for (String name : names) {
            registry.register(name, "scene", "color");
        }
        return registry;
    }

    @Test
    void unarmedReportDoesNotFire() {
        StepRegistry registry = registry("a", "b");
        List<String> fired = new ArrayList<>();
        registry.setListener(step -> fired.add(step.name()));
        assertFalse(registry.report("a"));
        assertEquals(List.of(), fired);
    }

    @Test
    void queuedDumpFiresUntilLatchThenStops() {
        StepRegistry registry = registry("a", "b", "c");
        registry.setLatchStep("b");
        List<String> fired = new ArrayList<>();
        registry.setListener(step -> fired.add(step.name()));
        registry.queueDump();
        assertTrue(registry.report("a"));
        assertTrue(registry.report("b"));
        assertTrue(registry.isDumped());
        assertFalse(registry.isDumpQueued());
        assertFalse(registry.report("c"));
        assertEquals(List.of("a", "b"), fired);
        registry.resetLatch();
        assertFalse(registry.isDumped());
        registry.queueDump();
        assertTrue(registry.report("c"));
        assertEquals(List.of("a", "b", "c"), fired);
    }

    @Test
    void singleStepFiresOnceAndUnknownIsRejected() {
        StepRegistry registry = registry("a", "b");
        List<String> fired = new ArrayList<>();
        registry.setListener(step -> fired.add(step.name()));
        assertFalse(registry.queueStep("nope"));
        assertTrue(registry.queueStep("b"));
        assertFalse(registry.report("a"));
        assertTrue(registry.report("b"));
        assertFalse(registry.report("b"));
        assertEquals(List.of("b"), fired);
        assertEquals(null, registry.singleQueued());
    }

    @Test
    void externallyArmedFiresWithoutQueue() {
        StepRegistry registry = registry("a", "last");
        registry.setLatchStep("last");
        assertTrue(registry.report("a", true));
        assertFalse(registry.isDumped());
        assertTrue(registry.report("last", true));
        assertTrue(registry.isDumped());
        assertFalse(registry.report("a", true));
    }

    @Test
    void anyArmedHonorsNamesAndLatch() {
        StepRegistry registry = registry("a", "b");
        registry.setLatchStep("a");
        assertFalse(registry.anyArmed(false, "a", "b"));
        assertTrue(registry.anyArmed(true, "a"));
        registry.queueStep("b");
        assertFalse(registry.anyArmed(false, "a"));
        assertTrue(registry.anyArmed(false, "a", "b"));
        assertTrue(registry.report("a", true));
        assertFalse(registry.anyArmed(true, "a", "b"));
    }

    @Test
    void renderStepsCommandUnboundAndBound() {
        CommandRegistry commands = new CommandRegistry();
        new RenderConsoleModule().register(commands);
        Json.Obj unbound = ((Json.Obj) Json.parse(commands.execute("render.steps").json())).obj("data");
        assertFalse(unbound.bool("bound"));
        assertFalse(unbound.bool("dumped"));
        assertEquals(0, unbound.arr("steps").size());
        assertFalse(commands.execute("render.steps step a").ok());

        StepRegistry registry = registry("alpha-step");
        registry.setLatchStep("alpha-step");
        RenderProbe.bindSteps(registry);
        Json.Obj bound = ((Json.Obj) Json.parse(commands.execute("render.steps").json())).obj("data");
        assertTrue(bound.bool("bound"));
        assertEquals(1, bound.arr("steps").size());
        assertEquals("alpha-step", ((Json.Obj) bound.arr("steps").get(0)).str("name"));

        CommandRegistry.Response queued = commands.execute("render.steps dump on");
        assertTrue(queued.ok());
        assertTrue(((Json.Obj) Json.parse(queued.json())).obj("data").bool("queued"));
        assertTrue(registry.isDumpQueued());

        assertTrue(commands.execute("render.steps step alpha-step").ok());
        assertFalse(commands.execute("render.steps step nope").ok());
        assertTrue(commands.execute("render.steps dump off").ok());
        assertFalse(registry.isDumpQueued());
    }
}
