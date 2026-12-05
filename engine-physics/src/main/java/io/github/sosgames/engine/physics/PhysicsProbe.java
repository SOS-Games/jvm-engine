package io.github.sosgames.engine.physics;

/** Collision world the console reads. Games bind the world under inspection. */
public final class PhysicsProbe {
    private static volatile PhysicsWorld world;

    private PhysicsProbe() {
    }

    public static void bind(PhysicsWorld world) {
        PhysicsProbe.world = world;
    }

    public static PhysicsWorld world() {
        return world;
    }
}
