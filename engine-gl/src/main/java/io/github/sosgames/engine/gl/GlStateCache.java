package io.github.sosgames.engine.gl;

import java.util.Arrays;

/**
 * Remembers the GL bindings a backend last issued. A method that returns false
 * means the value is already current and the backend can skip the call.
 */
public final class GlStateCache {
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private final int[] textures;
    private int program = UNKNOWN;
    private int blend = -1;
    private int depthTest = -1;
    private int cull = -1;
    private int issued;
    private int skipped;

    public GlStateCache(int textureUnits) {
        if (textureUnits < 1) {
            throw new IllegalArgumentException("textureUnits must be >= 1");
        }
        textures = new int[textureUnits];
        Arrays.fill(textures, UNKNOWN);
    }

    public boolean bindProgram(int program) {
        if (this.program == program) {
            skipped++;
            return false;
        }
        this.program = program;
        issued++;
        return true;
    }

    public boolean bindTexture(int unit, int texture) {
        if (unit < 0 || unit >= textures.length) {
            throw new IndexOutOfBoundsException("texture unit " + unit);
        }
        if (textures[unit] == texture) {
            skipped++;
            return false;
        }
        textures[unit] = texture;
        issued++;
        return true;
    }

    public boolean setBlend(boolean enabled) {
        int next = enabled ? 1 : 0;
        if (blend == next) {
            skipped++;
            return false;
        }
        blend = next;
        issued++;
        return true;
    }

    public boolean setDepthTest(boolean enabled) {
        int next = enabled ? 1 : 0;
        if (depthTest == next) {
            skipped++;
            return false;
        }
        depthTest = next;
        issued++;
        return true;
    }

    public boolean setCull(boolean enabled) {
        int next = enabled ? 1 : 0;
        if (cull == next) {
            skipped++;
            return false;
        }
        cull = next;
        issued++;
        return true;
    }

    public int issued() {
        return issued;
    }

    public int skipped() {
        return skipped;
    }

    public void reset() {
        program = UNKNOWN;
        blend = -1;
        depthTest = -1;
        cull = -1;
        Arrays.fill(textures, UNKNOWN);
        issued = 0;
        skipped = 0;
    }
}
