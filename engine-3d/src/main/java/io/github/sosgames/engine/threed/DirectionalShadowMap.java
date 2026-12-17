package io.github.sosgames.engine.threed;

import io.github.sosgames.engine.gl.RenderTarget;
import io.github.sosgames.engine.gl.RenderTargetBackend;
import io.github.sosgames.engine.gl.RenderTargetDesc;
import io.github.sosgames.engine.gl.RenderTargetFactory;

/**
 * One directional shadow-map cascade: an orthographic light camera, a
 * depth-texture render target, and the depth-only pass state sequence.
 *
 * <p>{@link #compute} builds the light view from a sun direction and a
 * center point (games pass the ground under the camera, so the terrain
 * stays inside the fixed near/far span at any eye height), snaps the
 * center to shadow texels in light space so walking does not swim the
 * map, and folds the [0,1] bias into {@link #biasMatrix}. The target is
 * created lazily through the caller's backend; a creation failure latches
 * {@link #broken} and disables the feature for the session. GL state proper
 * stays behind {@link PassState}; games implement it with their own calls
 * (including restoring their clip-depth convention after the pass).
 * Nothing here allocates after construction.
 */
public final class DirectionalShadowMap {
    /** GL operations the depth pass needs, in caller (game backend) terms. */
    public interface PassState {
        /** Binds the shadow target framebuffer and sets its viewport. */
        void bindTarget(RenderTarget target, int size);

        /** Selects the standard -1..1 clip range for the ortho depth pass. */
        void clipNegativeOneToOne();

        /** Depth test on with a less-than test, depth writes on, blend/cull/offsets
         *  and clip distances off, and color writes off. */
        void depthPassState();

        /** Clears depth to far (1). */
        void clearDepthToOne();

        /** Color writes back on, target unbound, caller's depth function restored. */
        void restoreAfterPass();

        /** Restores the caller's clip range (for example reversed-Z 0..1). */
        void clipZeroToOne();
    }

    private final int size;
    private final float eyeDist;
    private final float near;
    private final float far;
    private float half;
    private RenderTarget target;
    private boolean broken;
    private final float[] view = new float[16];
    private final float[] proj = new float[16];
    private final float[] combined = new float[16];
    private final float[] bias = new float[16];
    private final float[] center = new float[3];
    private final float[] corner = new float[3];

    public DirectionalShadowMap(int size, float eyeDist, float near, float far) {
        if (size < 1) {
            throw new IllegalArgumentException("size");
        }
        if (!(eyeDist > 0f) || !(near > 0f) || !(far > near)) {
            throw new IllegalArgumentException("range");
        }
        this.size = size;
        this.eyeDist = eyeDist;
        this.near = near;
        this.far = far;
    }

    public int size() {
        return size;
    }

    public float eyeDistance() {
        return eyeDist;
    }

    public float near() {
        return near;
    }

    public float far() {
        return far;
    }

    /** Half-size from the last {@link #compute} call. */
    public float halfSize() {
        return half;
    }

    /** Creates the depth target on first use. False when creation failed before. */
    public boolean ensureTarget(RenderTargetBackend backend) {
        if (target != null) {
            return true;
        }
        if (broken) {
            return false;
        }
        try {
            target = RenderTargetFactory.create(backend,
                RenderTargetDesc.rgba("shadow", size, size).depthTexture(true));
            return true;
        } catch (RuntimeException e) {
            broken = true;
            return false;
        }
    }

    public boolean available() {
        return target != null && !broken;
    }

    public boolean broken() {
        return broken;
    }

    public RenderTarget target() {
        return target;
    }

    public void dispose() {
        if (target != null) {
            target.dispose();
            target = null;
        }
    }

    /**
     * Builds view, projection, combined, and [0,1]-bias matrices for one
     * frame. The sun direction need not be normalized. The center snaps to
     * texels in light space; read it back with {@link #centerX} and kin or
     * {@link #snappedCenter}.
     */
    public void compute(float sunX, float sunY, float sunZ,
                        float centerX, float centerY, float centerZ, float halfSize) {
        float sx = sunX;
        float sy = sunY;
        float sz = sunZ;
        float len = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (len < 1e-6f) {
            sx = 0f;
            sy = 1f;
            sz = 0f;
            len = 1f;
        }
        sx /= len;
        sy /= len;
        sz /= len;
        float rx;
        float ry;
        float rz;
        if (Math.abs(sy) > 0.99f) {
            rx = 0f;
            ry = -sz;
            rz = sy;
        } else {
            rx = sz;
            ry = 0f;
            rz = -sx;
        }
        float rlen = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rlen < 1e-6f) {
            rx = 1f;
            ry = 0f;
            rz = 0f;
            rlen = 1f;
        }
        rx /= rlen;
        ry /= rlen;
        rz /= rlen;
        float ux = sy * rz - sz * ry;
        float uy = sz * rx - sx * rz;
        float uz = sx * ry - sy * rx;
        half = halfSize;
        float cx = centerX;
        float cy = centerY;
        float cz = centerZ;
        float texel = 2f * halfSize / size;
        float dotR = cx * rx + cy * ry + cz * rz;
        float dotU = cx * ux + cy * uy + cz * uz;
        float snapR = Math.round(dotR / texel) * texel - dotR;
        float snapU = Math.round(dotU / texel) * texel - dotU;
        cx += rx * snapR + ux * snapU;
        cy += ry * snapR + uy * snapU;
        cz += rz * snapR + uz * snapU;
        center[0] = cx;
        center[1] = cy;
        center[2] = cz;
        float eyeX = cx + sx * eyeDist;
        float eyeY = cy + sy * eyeDist;
        float eyeZ = cz + sz * eyeDist;
        java.util.Arrays.fill(view, 0f);
        view[0] = rx;
        view[1] = ux;
        view[2] = sx;
        view[4] = ry;
        view[5] = uy;
        view[6] = sy;
        view[8] = rz;
        view[9] = uz;
        view[10] = sz;
        view[12] = -(rx * eyeX + ry * eyeY + rz * eyeZ);
        view[13] = -(ux * eyeX + uy * eyeY + uz * eyeZ);
        view[14] = -(sx * eyeX + sy * eyeY + sz * eyeZ);
        view[15] = 1f;
        java.util.Arrays.fill(proj, 0f);
        proj[0] = 1f / halfSize;
        proj[5] = 1f / halfSize;
        proj[10] = -2f / (far - near);
        proj[14] = -(far + near) / (far - near);
        proj[15] = 1f;
        mul16(combined, proj, view);
        System.arraycopy(combined, 0, bias, 0, 16);
        bias[0] *= 0.5f;
        bias[1] *= 0.5f;
        bias[2] *= 0.5f;
        bias[4] *= 0.5f;
        bias[5] *= 0.5f;
        bias[6] *= 0.5f;
        bias[8] *= 0.5f;
        bias[9] *= 0.5f;
        bias[10] *= 0.5f;
        bias[12] = bias[12] * 0.5f + 0.5f;
        bias[13] = bias[13] * 0.5f + 0.5f;
        bias[14] = bias[14] * 0.5f + 0.5f;
    }

    /** Light view matrix (column-major). Valid after {@link #compute}. */
    public float[] viewMatrix() {
        return view;
    }

    /** Combined projection-times-view matrix (column-major). */
    public float[] combinedMatrix() {
        return combined;
    }

    /** Combined matrix with the [0,1] bias folded in. */
    public float[] biasMatrix() {
        return bias;
    }

    public float centerX() {
        return center[0];
    }

    public float centerY() {
        return center[1];
    }

    public float centerZ() {
        return center[2];
    }

    /** Writes the texel-snapped center used by the last {@link #compute}. */
    public void snappedCenter(float[] out) {
        out[0] = center[0];
        out[1] = center[1];
        out[2] = center[2];
    }

    /**
     * True when the world AABB overlaps the shadow ortho box in light view
     * space (half-size from the last {@link #compute}, near/far from here).
     */
    public boolean intersectsBox(float minX, float minY, float minZ,
                                 float maxX, float maxY, float maxZ) {
        float loX = Float.POSITIVE_INFINITY;
        float loY = Float.POSITIVE_INFINITY;
        float loZ = Float.POSITIVE_INFINITY;
        float hiX = Float.NEGATIVE_INFINITY;
        float hiY = Float.NEGATIVE_INFINITY;
        float hiZ = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 8; i++) {
            corner[0] = (i & 1) == 0 ? minX : maxX;
            corner[1] = (i & 2) == 0 ? minY : maxY;
            corner[2] = (i & 4) == 0 ? minZ : maxZ;
            float x = corner[0];
            float y = corner[1];
            float z = corner[2];
            float tx = view[0] * x + view[4] * y + view[8] * z + view[12];
            float ty = view[1] * x + view[5] * y + view[9] * z + view[13];
            float tz = view[2] * x + view[6] * y + view[10] * z + view[14];
            if (tx < loX) {
                loX = tx;
            }
            if (ty < loY) {
                loY = ty;
            }
            if (tz < loZ) {
                loZ = tz;
            }
            if (tx > hiX) {
                hiX = tx;
            }
            if (ty > hiY) {
                hiY = ty;
            }
            if (tz > hiZ) {
                hiZ = tz;
            }
        }
        return hiX >= -half && loX <= half && hiY >= -half && loY <= half
            && hiZ >= -far && loZ <= -near;
    }

    /** Runs the depth-pass state sequence into the shadow target. */
    public void beginPass(PassState state) {
        state.bindTarget(target, size);
        state.clipNegativeOneToOne();
        state.depthPassState();
        state.clearDepthToOne();
    }

    /** Restores caller state after the depth pass draws. */
    public void endPass(PassState state) {
        state.restoreAfterPass();
        state.clipZeroToOne();
    }

    /** Column-major out = a * b: column col of out is a times column col of b. */
    private static void mul16(float[] out, float[] a, float[] b) {
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                float sum = 0f;
                for (int k = 0; k < 4; k++) {
                    sum += a[k * 4 + row] * b[col * 4 + k];
                }
                out[col * 4 + row] = sum;
            }
        }
    }
}
