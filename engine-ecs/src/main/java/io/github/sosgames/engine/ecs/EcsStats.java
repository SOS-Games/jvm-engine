package io.github.sosgames.engine.ecs;

import io.github.sosgames.engine.console.Json;

public final class EcsStats {
    private EcsStats() {
    }

    public static Json.Obj toJson(EcsView world) {
        if (world == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("entities", 0)
                    .put("components", 0)
                    .put("systems", 0);
        }
        return Json.obj()
                .put("bound", true)
                .put("entities", world.entityCount())
                .put("components", world.componentCount())
                .put("systems", world.systemCount());
    }
}
