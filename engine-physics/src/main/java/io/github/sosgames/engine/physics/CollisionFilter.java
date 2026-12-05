package io.github.sosgames.engine.physics;

/**
 * A Bullet collision group and the mask it collides with. The numbers are the
 * game's. This type does not name World, actors, or terrain.
 */
public final class CollisionFilter {
    private final int group;
    private final int mask;

    public CollisionFilter(int group, int mask) {
        this.group = group;
        this.mask = mask;
    }

    public int group() {
        return group;
    }

    public int mask() {
        return mask;
    }
}
