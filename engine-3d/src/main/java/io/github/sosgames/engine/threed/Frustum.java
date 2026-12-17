package io.github.sosgames.engine.threed;

/**
 * Clip-space frustum planes extracted from a view-projection matrix,
 * with sphere and AABB tests. Planes come from row combinations of the
 * column-major matrix (left, right, bottom, top, near, far), each
 * normalized so a plane distance is a true signed distance; points
 * inside a plane are at distance zero or more. The AABB test is the
 * positive-vertex test per plane, matching the decisions the libGDX
 * frustum makes for the same boxes. One instance is reused across
 * tests; {@link #set} allocates nothing.
 */
public final class Frustum {
    /** Six planes x (a, b, c, d), normalized. */
    private final float[] planes = new float[24];

    /** Extracts planes from a column-major view-projection matrix (length 16). */
    public void set(float[] m) {
        if (m == null || m.length != 16) {
            throw new IllegalArgumentException("viewProj16");
        }
        // Rows of the column-major matrix: r0 = m[0],m[4],m[8],m[12];
        // r1 = m[1],m[5],m[9],m[13]; r2 = m[2],m[6],m[10],m[14];
        // r3 = m[3],m[7],m[11],m[15]. Plane i is r3 +/- its row.
        plane(0, m[3] + m[0], m[7] + m[4], m[11] + m[8], m[15] + m[12]);    // left: r3 + r0
        plane(4, m[3] - m[0], m[7] - m[4], m[11] - m[8], m[15] - m[12]);    // right: r3 - r0
        plane(8, m[3] + m[1], m[7] + m[5], m[11] + m[9], m[15] + m[13]);    // bottom: r3 + r1
        plane(12, m[3] - m[1], m[7] - m[5], m[11] - m[9], m[15] - m[13]);   // top: r3 - r1
        plane(16, m[3] + m[2], m[7] + m[6], m[11] + m[10], m[15] + m[14]);  // near: r3 + r2
        plane(20, m[3] - m[2], m[7] - m[6], m[11] - m[10], m[15] - m[14]);  // far: r3 - r2
    }

    private void plane(int at, float a, float b, float c, float d) {
        float len = (float) Math.sqrt(a * a + b * b + c * c);
        if (len > 0f) {
            float inv = 1.0f / len;
            a *= inv;
            b *= inv;
            c *= inv;
            d *= inv;
        }
        planes[at] = a;
        planes[at + 1] = b;
        planes[at + 2] = c;
        planes[at + 3] = d;
    }

    /** True when the axis-aligned box touches the frustum. */
    public boolean intersectsAabb(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        for (int p = 0; p < 24; p += 4) {
            float a = planes[p];
            float b = planes[p + 1];
            float c = planes[p + 2];
            float d = planes[p + 3];
            float px = a >= 0f ? maxX : minX;
            float py = b >= 0f ? maxY : minY;
            float pz = c >= 0f ? maxZ : minZ;
            if (a * px + b * py + c * pz + d < 0f) {
                return false;
            }
        }
        return true;
    }

    /** True when the sphere touches the frustum. */
    public boolean intersectsSphere(float cx, float cy, float cz, float radius) {
        for (int p = 0; p < 24; p += 4) {
            float d = planes[p] * cx + planes[p + 1] * cy + planes[p + 2] * cz + planes[p + 3];
            if (d < -radius) {
                return false;
            }
        }
        return true;
    }
}
