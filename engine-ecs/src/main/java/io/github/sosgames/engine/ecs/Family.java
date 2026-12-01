package io.github.sosgames.engine.ecs;

/** Entities that have every listed component type. An empty family matches every alive entity. */
public final class Family {
    private final Class<? extends Component>[] all;

    @SafeVarargs
    public static Family all(Class<? extends Component>... types) {
        if (types == null) {
            throw new IllegalArgumentException("types");
        }
        for (Class<? extends Component> type : types) {
            if (type == null) {
                throw new IllegalArgumentException("null component type");
            }
        }
        return new Family(types.clone());
    }

    private Family(Class<? extends Component>[] all) {
        this.all = all;
    }

    boolean matches(EcsWorld.Slot slot) {
        for (int i = 0; i < all.length; i++) {
            if (!slot.components.containsKey(all[i])) {
                return false;
            }
        }
        return true;
    }
}
