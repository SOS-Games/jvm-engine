package io.github.sosgames.engine.physics;

/**
 * How a rigid body should move. Defaults leave push and Morrowind filters alone.
 * A game fills this in before {@link PhysicsWorld#addBox}.
 */
public final class BodyConfig {
    public float friction = 0.5f;
    public float restitution;
    public float linearDamping;
    public float angularDamping;
    public float linearSleep = 0.8f;
    public float angularSleep = 1f;
    public boolean ccd;
    public float ccdRadius;
    /** Motion longer than this, in one step, turns CCD on. */
    public float ccdThreshold = 0.2f;
    public int group = 1;
    public int mask = -1;
    /** Mass stays zero. The game sets a new transform each tick. */
    public boolean kinematic;
}
