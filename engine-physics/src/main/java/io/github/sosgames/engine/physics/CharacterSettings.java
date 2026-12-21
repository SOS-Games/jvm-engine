package io.github.sosgames.engine.physics;

/**
 * Capsule and step limits for {@link CharacterMotor}. A game fills these in.
 * Nothing here is a Morrowind constant.
 */
public final class CharacterSettings {
    private final float height;
    private final float radius;
    private final float eyeHeight;
    private final float stepUp;
    private final float stepDown;
    private final float groundOffset;
    private final float gravity;
    private final float margin;
    private final float slice;
    private final float maxSliceSeconds;
    private final float maxSlopeCos;
    private final float rayLength;
    private final float groundRayLift;
    private final float ceilingProbe;
    private final int group;
    private final int mask;
    private final int slopeMask;

    public CharacterSettings(float height, float radius, float eyeHeight, float stepUp, float stepDown,
        float groundOffset, float gravity, float margin, float slice, float maxSliceSeconds,
        float maxSlopeDegrees, float rayLength, float groundRayLift, float ceilingProbe, int group, int mask,
        int slopeMask) {
        if (!(height > radius * 2f) || !(radius > 0f) || !(eyeHeight > 0f)) {
            throw new IllegalArgumentException("capsule");
        }
        if (!(stepUp >= 0f) || !(stepDown >= 0f) || !(groundOffset >= 0f) || !(margin >= 0f)) {
            throw new IllegalArgumentException("step");
        }
        if (!(slice > 0f) || !(maxSliceSeconds > 0f) || !(rayLength > 0f) || !(groundRayLift > 0f)
            || !(ceilingProbe > 0f)) {
            throw new IllegalArgumentException("slice");
        }
        if (!(maxSlopeDegrees > 0f) || !(maxSlopeDegrees < 90f)) {
            throw new IllegalArgumentException("slope");
        }
        this.height = height;
        this.radius = radius;
        this.eyeHeight = eyeHeight;
        this.stepUp = stepUp;
        this.stepDown = stepDown;
        this.groundOffset = groundOffset;
        this.gravity = gravity;
        this.margin = margin;
        this.slice = slice;
        this.maxSliceSeconds = maxSliceSeconds;
        this.maxSlopeCos = (float) Math.cos(Math.toRadians(maxSlopeDegrees));
        this.rayLength = rayLength;
        this.groundRayLift = groundRayLift;
        this.ceilingProbe = ceilingProbe;
        this.group = group;
        this.mask = mask;
        this.slopeMask = slopeMask;
    }

    public float height() {
        return height;
    }

    public float radius() {
        return radius;
    }

    public float halfHeight() {
        return height * 0.5f;
    }

    public float eyeHeight() {
        return eyeHeight;
    }

    public float stepUp() {
        return stepUp;
    }

    public float stepDown() {
        return stepDown;
    }

    public float groundOffset() {
        return groundOffset;
    }

    public float gravity() {
        return gravity;
    }

    public float margin() {
        return margin;
    }

    public float slice() {
        return slice;
    }

    public float maxSliceSeconds() {
        return maxSliceSeconds;
    }

    public float maxSlopeCos() {
        return maxSlopeCos;
    }

    public float rayLength() {
        return rayLength;
    }

    public float groundRayLift() {
        return groundRayLift;
    }

    public float ceilingProbe() {
        return ceilingProbe;
    }

    public int group() {
        return group;
    }

    public int mask() {
        return mask;
    }

    public int slopeMask() {
        return slopeMask;
    }

    /** Push impulse. Zero, the default, does not move dynamic bodies. */
    public void setPush(float impulse, float maxMass) {
        if (impulse < 0f || maxMass < 0f) {
            throw new IllegalArgumentException("push");
        }
        pushImpulse = impulse;
        pushMass = maxMass;
    }

    /** Mass at or under this is debris and does not stop the capsule. */
    public void setDebrisMass(float mass) {
        if (mass < 0f) {
            throw new IllegalArgumentException("debris");
        }
        debrisMass = mass;
    }

    public float pushImpulse() {
        return pushImpulse;
    }

    public float pushMass() {
        return pushMass;
    }

    public float debrisMass() {
        return debrisMass;
    }

    /** Gravity multiplier. 1 is full gravity (the default); 0 holds altitude. */
    public void setGravityScale(float scale) {
        if (scale < 0f || Float.isNaN(scale)) {
            throw new IllegalArgumentException("gravityScale");
        }
        gravityScale = scale;
    }

    public float gravityScale() {
        return gravityScale;
    }

    private float pushImpulse;
    private float pushMass = 20f;
    private float debrisMass = 1f;
    private float gravityScale = 1f;
}
