package io.github.sosgames.engine.procgen.dungeon;

import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;
import io.github.sosgames.engine.procgen.dungeon.common.SeededRandom;

/** Runs optional placers after the rooms exist. An empty list does not touch the random stream. */
public final class FeatureHooks {
    private FeatureHooks() {
    }

    public static void apply(Dungeon dungeon, LayoutConfig config) {
        if (config.placers.isEmpty()) {
            return;
        }
        SeededRandom random = new SeededRandom(dungeon.seed ^ 0x9E3779B97F4A7C15L);
        for (FeaturePlacer placer : config.placers) {
            placer.place(dungeon, random);
        }
    }
}
