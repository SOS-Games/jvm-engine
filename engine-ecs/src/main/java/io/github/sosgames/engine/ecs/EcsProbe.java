package io.github.sosgames.engine.ecs;

import com.badlogic.ashley.core.Engine;

/** Ashley {@link Engine} the console reads. Games bind the engine under inspection. */
public final class EcsProbe {
    private static volatile Engine engine;

    private EcsProbe() {
    }

    public static void bind(Engine engine) {
        EcsProbe.engine = engine;
    }

    public static Engine engine() {
        return engine;
    }

    public static EcsView view() {
        Engine current = engine;
        return current == null ? null : EcsView.of(current);
    }
}
