package io.github.sosgames.engine.ecs;

import com.badlogic.ashley.core.Component;
import com.badlogic.ashley.core.Engine;
import com.badlogic.ashley.core.Entity;
import com.badlogic.ashley.core.EntityRef;
import com.badlogic.ashley.core.EntitySystem;
import com.badlogic.ashley.utils.ImmutableArray;

import io.github.sosgames.engine.console.Json;

public final class EcsStats {
    private EcsStats() {
    }

    public static Json.Obj stats(Engine engine) {
        if (engine == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("entities", 0)
                    .put("components", 0)
                    .put("systems", 0)
                    .put("families", 0);
        }
        EcsView view = EcsView.of(engine);
        return Json.obj()
                .put("bound", true)
                .put("entities", view.entityCount())
                .put("components", view.componentCount())
                .put("systems", view.systemCount())
                .put("families", view.familyCount());
    }

    public static Json.Obj systems(Engine engine) {
        Json.Arr list = Json.arr();
        if (engine != null) {
            ImmutableArray<EntitySystem> systems = engine.getSystems();
            for (int i = 0; i < systems.size(); i++) {
                EntitySystem system = systems.get(i);
                list.add(Json.obj()
                        .put("class", system.getClass().getName())
                        .put("priority", system.priority)
                        .put("enabled", system.checkProcessing()));
            }
        }
        return Json.obj()
                .put("bound", engine != null)
                .put("systems", list);
    }

    public static Json.Obj entities(Engine engine) {
        Json.Arr list = Json.arr();
        if (engine != null) {
            ImmutableArray<Entity> entities = engine.getEntities();
            for (int i = 0; i < entities.size(); i++) {
                Entity entity = entities.get(i);
                long ref = entity.ref();
                list.add(Json.obj()
                        .put("index", entity.getIndex())
                        .put("generation", EntityRef.generation(ref))
                        .put("ref", EntityRef.toString(ref))
                        .put("components", componentNames(entity)));
            }
        }
        return Json.obj()
                .put("bound", engine != null)
                .put("entities", list);
    }

    private static Json.Arr componentNames(Entity entity) {
        Json.Arr names = Json.arr();
        ImmutableArray<Component> components = entity.getComponents();
        for (int i = 0; i < components.size(); i++) {
            names.add(components.get(i).getClass().getName());
        }
        return names;
    }
}
