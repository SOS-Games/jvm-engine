package io.github.sosgames.engine.physics;

/**
 * What a moving platform did to a character this frame.
 * {@code blocked} means the push ran into static geometry and stopped short.
 */
public final class PushReport {
    public boolean pushed;
    public boolean blocked;
    public float x;
    public float y;
    public float z;

    void clear() {
        pushed = false;
        blocked = false;
        x = 0f;
        y = 0f;
        z = 0f;
    }
}
