package io.github.sosgames.engine.threed;

/**
 * One point light for {@link LightSelector}. Plain mutable struct: games
 * fill reused instances from their own light types each frame. Position
 * and attenuation follow the usual constant/linear/quadratic falloff with
 * a hard reach of twice {@link #radius} in the selector.
 */
public final class Light {
    public float x;
    public float y;
    public float z;
    public float red;
    public float green;
    public float blue;
    public float radius;
    public float constant;
    public float linear;
    public float quadratic;

    public Light() {
    }

    public void set(float x, float y, float z, float red, float green, float blue,
                    float radius, float constant, float linear, float quadratic) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.radius = radius;
        this.constant = constant;
        this.linear = linear;
        this.quadratic = quadratic;
    }
}
