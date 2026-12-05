package io.github.sosgames.engine.physics;

/** One sweep, ray, or contact. Reused. Callers copy the fields they still need. */
public final class SweepHit {
    public boolean ok;
    public boolean walkable;
    public float depth;
    public float fraction = 1f;
    public float y;
    public float nx;
    public float ny = 1f;
    public float nz;
    public float px;
    public float py;
    public float pz;
    /** Body id of the hit, or 0 when the object was not tracked. */
    public int hitId;

    public void clear() {
        ok = false;
        walkable = false;
        depth = 0f;
        fraction = 1f;
        y = 0f;
        nx = 0f;
        ny = 1f;
        nz = 0f;
        hitId = 0;
    }
}
