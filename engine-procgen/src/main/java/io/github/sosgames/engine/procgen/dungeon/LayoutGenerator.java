package io.github.sosgames.engine.procgen.dungeon;

import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;

/** One way to fill a grid with rooms and passages. */
public interface LayoutGenerator {
    Dungeon generate(LayoutConfig config, long seed);
}
