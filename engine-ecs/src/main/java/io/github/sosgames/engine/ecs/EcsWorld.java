package io.github.sosgames.engine.ecs;

import java.util.IdentityHashMap;
import java.util.function.IntConsumer;

/**
 * Small ECS world a game can run beside a scene graph. Ids pack a slot and a
 * generation so a destroyed handle cannot touch the entity that reused the slot.
 */
public final class EcsWorld implements EcsView {
    static final int SLOT_BITS = 20;
    static final int SLOT_MASK = (1 << SLOT_BITS) - 1;
    private static final int MAX_SLOTS = 1 << SLOT_BITS;

    private Slot[] slots = new Slot[16];
    private int[] free = new int[16];
    private int freeCount;
    private int highWater;
    private int alive;
    private int components;

    private EcsSystem[] systems = new EcsSystem[4];
    private int systemCount;

    public int create() {
        int slot;
        if (freeCount > 0) {
            slot = free[--freeCount];
        } else {
            if (highWater == MAX_SLOTS) {
                throw new IllegalStateException("entity slot limit");
            }
            if (highWater == slots.length) {
                grow();
            }
            slots[highWater] = new Slot();
            slot = highWater++;
        }
        Slot entity = slots[slot];
        entity.alive = true;
        entity.generation++;
        alive++;
        return id(slot, entity.generation);
    }

    public void destroy(int entity) {
        Slot slot = aliveSlot(entity);
        components -= slot.components.size();
        slot.components.clear();
        slot.alive = false;
        alive--;
        if (freeCount == free.length) {
            free = java.util.Arrays.copyOf(free, free.length << 1);
        }
        free[freeCount++] = slotIndex(entity);
    }

    public <T extends Component> void add(int entity, T component) {
        if (component == null) {
            throw new IllegalArgumentException("component");
        }
        Slot slot = aliveSlot(entity);
        @SuppressWarnings("unchecked")
        Class<T> type = (Class<T>) component.getClass();
        if (slot.components.put(type, component) == null) {
            components++;
        }
    }

    public <T extends Component> T get(int entity, Class<T> type) {
        if (type == null) {
            throw new IllegalArgumentException("type");
        }
        return type.cast(aliveSlot(entity).components.get(type));
    }

    public boolean remove(int entity, Class<? extends Component> type) {
        if (type == null) {
            throw new IllegalArgumentException("type");
        }
        if (aliveSlot(entity).components.remove(type) == null) {
            return false;
        }
        components--;
        return true;
    }

    public void addSystem(EcsSystem system) {
        if (system == null) {
            throw new IllegalArgumentException("system");
        }
        if (systemCount == systems.length) {
            systems = java.util.Arrays.copyOf(systems, systems.length << 1);
        }
        systems[systemCount++] = system;
    }

    public void update(float deltaSeconds) {
        for (int i = 0; i < systemCount; i++) {
            systems[i].update(this, deltaSeconds);
        }
    }

    public void forEach(Family family, IntConsumer consumer) {
        if (family == null || consumer == null) {
            throw new IllegalArgumentException("family");
        }
        for (int i = 0; i < highWater; i++) {
            Slot slot = slots[i];
            if (slot != null && slot.alive && family.matches(slot)) {
                consumer.accept(id(i, slot.generation));
            }
        }
    }

    @Override
    public int entityCount() {
        return alive;
    }

    @Override
    public int componentCount() {
        return components;
    }

    @Override
    public int systemCount() {
        return systemCount;
    }

    private Slot aliveSlot(int entity) {
        int index = slotIndex(entity);
        if (index < 0 || index >= highWater) {
            throw new IllegalArgumentException("bad entity " + entity);
        }
        Slot slot = slots[index];
        if (!slot.alive || slot.generation != generation(entity)) {
            throw new IllegalArgumentException("stale entity " + entity);
        }
        return slot;
    }

    private void grow() {
        int cap = Math.min(slots.length << 1, MAX_SLOTS);
        slots = java.util.Arrays.copyOf(slots, cap);
    }

    static int id(int slot, int generation) {
        return (generation << SLOT_BITS) | slot;
    }

    static int slotIndex(int entity) {
        return entity & SLOT_MASK;
    }

    static int generation(int entity) {
        return entity >>> SLOT_BITS;
    }

    static final class Slot {
        final IdentityHashMap<Class<? extends Component>, Component> components = new IdentityHashMap<>();
        int generation;
        boolean alive;
    }
}
