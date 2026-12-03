package io.github.sosgames.engine.ecs;

import com.badlogic.ashley.core.Engine;
import com.badlogic.ashley.core.Entity;
import com.badlogic.ashley.utils.ImmutableArray;

import java.lang.reflect.Field;

/**
 * Read-only counts over an Ashley {@link Engine}. Games keep the engine; the console reads this view.
 */
public final class EcsView {
    private final Engine engine;

    public static EcsView of(Engine engine) {
        if (engine == null) {
            throw new IllegalArgumentException("engine");
        }
        return new EcsView(engine);
    }

    private EcsView(Engine engine) {
        this.engine = engine;
    }

    public Engine engine() {
        return engine;
    }

    public int entityCount() {
        return engine.getEntities().size();
    }

    public int componentCount() {
        ImmutableArray<Entity> entities = engine.getEntities();
        int count = 0;
        for (int i = 0; i < entities.size(); i++) {
            count += entities.get(i).getComponents().size();
        }
        return count;
    }

    public int systemCount() {
        return engine.getSystems().size();
    }

    /**
     * Families Ashley has registered on this engine, via {@code getEntitiesFor} or an entity listener.
     * The registry is package-private in the pinned fork, so this reads {@code Engine.familyManager.families}.
     */
    public int familyCount() {
        try {
            Field managerField = Engine.class.getDeclaredField("familyManager");
            managerField.setAccessible(true);
            Object manager = managerField.get(engine);
            Field familiesField = manager.getClass().getDeclaredField("families");
            familiesField.setAccessible(true);
            Object families = familiesField.get(manager);
            return families.getClass().getField("size").getInt(families);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot read Ashley family count", ex);
        }
    }
}
