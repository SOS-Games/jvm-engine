package io.github.sosgames.engine.ecs;

/** World the {@code ecs.stats} command reads. Games bind the world under inspection. */
public final class EcsProbe {
    private static volatile EcsView world;

    private EcsProbe() {
    }

    public static void bind(EcsView world) {
        EcsProbe.world = world;
    }

    public static EcsView world() {
        return world;
    }
}
