package io.github.sosgames.engine.threed;

import java.util.Arrays;

/**
 * SoA list of drawables. Call {@link #ensureCapacity} once per frame resize;
 * {@link #submit} then writes in place. {@link #clear} keeps the arrays.
 */
public final class FlatRenderList implements RenderSubmitter {
    private int[] mesh = new int[16];
    private int[] material = new int[16];
    private int[] shader = new int[16];
    private int[] sortKey = new int[16];
    private float[] depth = new float[16];
    private int count;

    public void ensureCapacity(int min) {
        if (min <= mesh.length) {
            return;
        }
        int cap = mesh.length;
        while (cap < min) {
            cap <<= 1;
        }
        mesh = Arrays.copyOf(mesh, cap);
        material = Arrays.copyOf(material, cap);
        shader = Arrays.copyOf(shader, cap);
        sortKey = Arrays.copyOf(sortKey, cap);
        depth = Arrays.copyOf(depth, cap);
    }

    @Override
    public int submit(int meshId, int materialId, int shaderId, int sortKey, float depth) {
        ensureCapacity(count + 1);
        int index = count++;
        mesh[index] = meshId;
        material[index] = materialId;
        shader[index] = shaderId;
        this.sortKey[index] = sortKey;
        this.depth[index] = depth;
        return index;
    }

    public void clear() {
        count = 0;
    }

    public int size() {
        return count;
    }

    public int capacity() {
        return mesh.length;
    }

    public int mesh(int index) {
        return mesh[check(index)];
    }

    public int material(int index) {
        return material[check(index)];
    }

    public int shader(int index) {
        return shader[check(index)];
    }

    public int sortKey(int index) {
        return sortKey[check(index)];
    }

    public float depth(int index) {
        return depth[check(index)];
    }

    private int check(int index) {
        if (index < 0 || index >= count) {
            throw new IndexOutOfBoundsException("item " + index);
        }
        return index;
    }
}
