package io.github.sosgames.engine.physics;

import com.badlogic.gdx.physics.bullet.collision.btCapsuleShape;
import com.badlogic.gdx.physics.bullet.collision.btCollisionShape;

import java.util.HashMap;
import java.util.IdentityHashMap;

/**
 * One capsule shape per radius and height. Actors that match share it.
 * The count drops to zero when the last user lets go, and the shape is disposed.
 */
final class CapsuleCache {
    private final HashMap<Long, Slot> slots = new HashMap<>();
    private final IdentityHashMap<btCapsuleShape, Long> keys = new IdentityHashMap<>();
    private int hits;

    int hits() {
        return hits;
    }

    int size() {
        return slots.size();
    }

    void collect(IdentityHashMap<btCollisionShape, Boolean> into) {
        for (Slot slot : slots.values()) {
            into.put(slot.shape, Boolean.TRUE);
        }
    }

    btCapsuleShape acquire(float radius, float height) {
        long key = key(radius, height);
        Slot slot = slots.get(key);
        if (slot != null) {
            slot.refs++;
            hits++;
            return slot.shape;
        }
        float cylinder = Math.max(0.01f, height - 2f * radius);
        btCapsuleShape shape = new btCapsuleShape(radius, cylinder);
        slot = new Slot(shape);
        slots.put(key, slot);
        keys.put(shape, key);
        return shape;
    }

    void release(btCapsuleShape shape) {
        if (shape == null) {
            return;
        }
        Long key = keys.get(shape);
        if (key == null) {
            return;
        }
        Slot slot = slots.get(key);
        if (slot == null) {
            return;
        }
        slot.refs--;
        if (slot.refs > 0) {
            return;
        }
        slots.remove(key);
        keys.remove(shape);
        shape.dispose();
    }

    void dispose() {
        for (Slot slot : slots.values()) {
            slot.shape.dispose();
        }
        slots.clear();
        keys.clear();
    }

    private static long key(float radius, float height) {
        return ((long) Float.floatToIntBits(radius) << 32) ^ (Float.floatToIntBits(height) & 0xffffffffL);
    }

    private static final class Slot {
        final btCapsuleShape shape;
        int refs = 1;

        Slot(btCapsuleShape shape) {
            this.shape = shape;
        }
    }
}
