package io.github.sosgames.engine.procgen;

import io.github.sosgames.engine.console.CommandRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProcgenConsoleModuleTest {
    private static CommandRegistry registry() {
        CommandRegistry registry = new CommandRegistry();
        new ProcgenConsoleModule().register(registry);
        return registry;
    }

    @Test
    void stylesListBothWithAccretionDefault() {
        CommandRegistry.Response response = registry().execute("procgen.styles");
        assertTrue(response.ok(), response.json());
        assertTrue(response.json().contains("\"corridor\""), response.json());
        assertTrue(response.json().contains("\"accretion\""), response.json());
        assertTrue(response.json().contains("\"default\":\"accretion\""), response.json());
    }

    @Test
    void dungeonIsDeterministicAndCounted() {
        CommandRegistry registry = registry();
        CommandRegistry.Response first = registry.execute("procgen.dungeon --style corridor --seed 1");
        CommandRegistry.Response second = registry.execute("procgen.dungeon --style corridor --seed 1");
        assertTrue(first.ok(), first.json());
        assertEquals(first.json(), second.json());
        assertTrue(first.json().contains("\"style\":\"corridor\""), first.json());
        assertTrue(first.json().contains("\"seed\":1"), first.json());
        assertTrue(first.json().contains("\"rooms\":"), first.json());
        assertTrue(first.json().contains("\"placementsByType\":"), first.json());
        assertTrue(first.json().contains("##########"), first.json());
    }

    @Test
    void unknownStyleFails() {
        CommandRegistry.Response response = registry().execute("procgen.dungeon --style nope --seed 1");
        assertFalse(response.ok(), response.json());
    }

    @Test
    void statsCoverSeedRange() {
        CommandRegistry.Response response =
                registry().execute("procgen.stats --style accretion --from 1 --to 2");
        assertTrue(response.ok(), response.json());
        assertTrue(response.json().contains("\"count\":2"), response.json());
        assertTrue(response.json().contains("\"totalMillis\":"), response.json());
    }
}
