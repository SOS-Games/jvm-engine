package io.github.sosgames.engine.threed;

/**
 * Allocation-free nearest-light picker. A light reaches a mesh when the
 * distance from its position to the mesh world AABB is at most twice its
 * radius (with no bounds, the distance to the given origin point).
 * Reaching lights rank by squared distance to the box center (or the
 * origin point) divided by radius, so closer and larger lights win
 * (components/sceneutil/lightmanager.cpp:1108-1116 @ f4bec41); the
 * {@code maxLights} best-ranked win: a candidate replaces the current
 * worst slot only when strictly better, so ties keep the earlier light.
 * Slot order after picking is slot order, not rank order.
 *
 * <p>{@link #select} reports whether the pick changed since the last call,
 * so callers can skip re-uploading uniforms for an unchanged pick. Call
 * {@link #resetPick} at pass seams where the caller wants a forced upload,
 * and {@link #resetStats} once per frame for the {@code lights.stats}
 * counters. Nothing here allocates after construction.
 */
public final class LightSelector {
    private final int max;
    private final float[] pickD2;
    private final int[] pickIdx;
    private final int[] lastPick;
    private int lastCount = -1;
    private long calls;
    private long uploadsSkipped;
    private long totalPicked;
    private int maxPicked;

    public LightSelector(int maxLights) {
        if (maxLights < 1) {
            throw new IllegalArgumentException("maxLights");
        }
        max = maxLights;
        pickD2 = new float[maxLights];
        pickIdx = new int[maxLights];
        lastPick = new int[maxLights];
    }

    public int maxLights() {
        return max;
    }

    /** Origin-point overload for meshes with no valid bounds. */
    public boolean select(Light[] lights, int count, float originX, float originY, float originZ) {
        return select(lights, count, false, 0f, 0f, 0f, 0f, 0f, 0f, originX, originY, originZ);
    }

    /**
     * Picks the nearest reaching lights for one mesh. Returns true when the
     * pick differs from the previous call and uniforms should be uploaded.
     */
    public boolean select(Light[] lights, int count, boolean haveBox,
                          float minX, float minY, float minZ,
                          float maxX, float maxY, float maxZ,
                          float originX, float originY, float originZ) {
        java.util.Arrays.fill(pickD2, Float.POSITIVE_INFINITY);
        java.util.Arrays.fill(pickIdx, -1);
        for (int i = 0; i < count; i++) {
            Light light = lights[i];
            float reach = light.radius * 2f;
            if (reach <= 0f) {
                continue;
            }
            float rank;
            if (haveBox) {
                float reachD2 = boxDistSq(light.x, light.y, light.z, minX, minY, minZ, maxX, maxY, maxZ);
                if (reachD2 > reach * reach) {
                    continue;
                }
                float dx = light.x - (minX + maxX) * 0.5f;
                float dy = light.y - (minY + maxY) * 0.5f;
                float dz = light.z - (minZ + maxZ) * 0.5f;
                rank = (dx * dx + dy * dy + dz * dz) / light.radius;
            } else {
                float dx = light.x - originX;
                float dy = light.y - originY;
                float dz = light.z - originZ;
                float d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > reach * reach) {
                    continue;
                }
                rank = d2 / light.radius;
            }
            int worst = 0;
            for (int s = 1; s < max; s++) {
                if (pickD2[s] > pickD2[worst]) {
                    worst = s;
                }
            }
            if (rank < pickD2[worst]) {
                pickD2[worst] = rank;
                pickIdx[worst] = i;
            }
        }
        int picked = pickedCount();
        calls++;
        totalPicked += picked;
        if (picked > maxPicked) {
            maxPicked = picked;
        }
        boolean same = picked == lastCount;
        if (same) {
            for (int s = 0; s < max; s++) {
                if (pickIdx[s] != lastPick[s]) {
                    same = false;
                    break;
                }
            }
        }
        if (same) {
            uploadsSkipped++;
            return false;
        }
        System.arraycopy(pickIdx, 0, lastPick, 0, max);
        lastCount = picked;
        return true;
    }

    /** Lights in the current pick. */
    public int pickedCount() {
        int n = 0;
        for (int s = 0; s < max; s++) {
            if (pickIdx[s] >= 0) {
                n++;
            }
        }
        return n;
    }

    /** Input index picked for a slot, or -1 when the slot is empty. */
    public int pickedIndex(int slot) {
        return pickIdx[slot];
    }

    /**
     * Writes the current pick into caller float buffers in slot order:
     * positions (3 per light), diffuse colors (3), and attenuation
     * (constant, linear, quadratic, radius per light). Returns the count
     * written. Buffers must hold at least {@code maxLights} lights.
     */
    public int fillArrays(Light[] lights, float[] pos, float[] diffuse, float[] atten) {
        int count = 0;
        for (int s = 0; s < max; s++) {
            int idx = pickIdx[s];
            if (idx < 0) {
                continue;
            }
            Light light = lights[idx];
            pos[count * 3] = light.x;
            pos[count * 3 + 1] = light.y;
            pos[count * 3 + 2] = light.z;
            diffuse[count * 3] = light.red;
            diffuse[count * 3 + 1] = light.green;
            diffuse[count * 3 + 2] = light.blue;
            atten[count * 4] = light.constant;
            atten[count * 4 + 1] = light.linear;
            atten[count * 4 + 2] = light.quadratic;
            atten[count * 4 + 3] = light.radius;
            count++;
        }
        return count;
    }

    /** Forgets the last pick so the next {@link #select} always uploads. */
    public void resetPick() {
        lastCount = -1;
    }

    public void resetStats() {
        calls = 0;
        uploadsSkipped = 0;
        totalPicked = 0;
        maxPicked = 0;
    }

    /** {@link #select} calls since {@link #resetStats}. */
    public long calls() {
        return calls;
    }

    /** Picks returned unchanged (uniform upload skipped) since reset. */
    public long uploadsSkipped() {
        return uploadsSkipped;
    }

    /** Sum of picked counts over all calls since reset. */
    public long totalPicked() {
        return totalPicked;
    }

    /** Largest single pick since reset. */
    public int maxPicked() {
        return maxPicked;
    }

    /** Average picked per call since reset, or 0 when no calls ran. */
    public double averagePicked() {
        return calls == 0 ? 0.0 : (double) totalPicked / (double) calls;
    }

    private static float boxDistSq(float x, float y, float z,
                                   float minX, float minY, float minZ,
                                   float maxX, float maxY, float maxZ) {
        float d2 = 0f;
        if (x < minX) {
            float d = minX - x;
            d2 += d * d;
        } else if (x > maxX) {
            float d = x - maxX;
            d2 += d * d;
        }
        if (y < minY) {
            float d = minY - y;
            d2 += d * d;
        } else if (y > maxY) {
            float d = y - maxY;
            d2 += d * d;
        }
        if (z < minZ) {
            float d = minZ - z;
            d2 += d * d;
        } else if (z > maxZ) {
            float d = z - maxZ;
            d2 += d * d;
        }
        return d2;
    }
}
