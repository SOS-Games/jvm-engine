package io.github.sosgames.engine.threed;

final class Matrices {
    private Matrices() {
    }

    static float[] identity() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1f;
        return m;
    }

    static float[] copy(float[] matrix) {
        if (matrix == null || matrix.length != 16) {
            throw new IllegalArgumentException("matrix must have 16 floats");
        }
        return java.util.Arrays.copyOf(matrix, 16);
    }
}
