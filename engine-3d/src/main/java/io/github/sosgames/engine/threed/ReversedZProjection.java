package io.github.sosgames.engine.threed;

import java.util.Arrays;

/**
 * Perspective projection matrices in column-major {@code float[16]}
 * layout (the libGDX {@code Matrix4.val} order), with the reversed-Z
 * patch a depth-GEQUAL renderer needs. The standard form replicates
 * libGDX {@code Matrix4.setToProjection} operation for operation, so a
 * game that built its projection there gets identical floats here.
 * Reversed-Z then rewrites only the depth row: with clip control
 * (zero-to-one depth) near maps to window depth 1 and far to 0 through
 * {@code n / (f - n)} and {@code f * n / (f - n)}; the fallback negates
 * the standard depth row for a negative-one-to-one clip volume. The
 * camera matrix itself stays standard for culling either way.
 */
public final class ReversedZProjection {
    private ReversedZProjection() {
    }

    /** Standard OpenGL perspective matrix into {@code out} (length 16). */
    public static void perspective(float fovDegrees, float aspect, float near, float far, float[] out) {
        if (out == null || out.length != 16) {
            throw new IllegalArgumentException("out");
        }
        Arrays.fill(out, 0f);
        float tanHalf = (float) Math.tan(Math.toRadians(fovDegrees) * 0.5);
        out[0] = 1.0f / (tanHalf * aspect);
        out[5] = 1.0f / tanHalf;
        out[10] = -((far + near) / (far - near));
        out[14] = -((2.0f * far * near) / (far - near));
        out[11] = -1.0f;
    }

    /** Reversed-Z perspective matrix into {@code out} (length 16). */
    public static void perspectiveReversedZ(float fovDegrees, float aspect, float near, float far,
                                            boolean clipZeroToOne, float[] out) {
        perspective(fovDegrees, aspect, near, far, out);
        applyReversedZ(out, near, far, clipZeroToOne);
    }

    /**
     * Rewrites the depth row (elements 10 and 14) of an existing
     * standard perspective matrix in place, exactly as the game-side
     * patch does today.
     */
    public static void applyReversedZ(float[] proj16, float near, float far, boolean clipZeroToOne) {
        if (proj16 == null || proj16.length != 16) {
            throw new IllegalArgumentException("proj16");
        }
        float n = Math.abs(near);
        float f = Math.abs(far);
        if (n < 1e-4f) {
            n = 1e-4f;
        }
        if (!(f > n)) {
            f = n + 1f;
        }
        if (clipZeroToOne) {
            proj16[10] = n / (f - n);
            proj16[14] = (f * n) / (f - n);
        } else {
            proj16[10] = -proj16[10];
            proj16[14] = -proj16[14];
        }
    }
}
