package io.github.sosgames.engine.threed;

public final class Orderings {
    private Orderings() {
    }

    /** Lower sort key, then nearer depth, then earlier submit. */
    public static final RenderOrdering SORT_KEY = (list, a, b) -> {
        int byKey = Integer.compare(list.sortKey(a), list.sortKey(b));
        if (byKey != 0) {
            return byKey;
        }
        int byDepth = Float.compare(list.depth(a), list.depth(b));
        if (byDepth != 0) {
            return byDepth;
        }
        return Integer.compare(a, b);
    };

    public static final RenderOrdering FRONT_TO_BACK = (list, a, b) -> {
        int byDepth = Float.compare(list.depth(a), list.depth(b));
        return byDepth != 0 ? byDepth : Integer.compare(a, b);
    };

    public static final RenderOrdering BACK_TO_FRONT = (list, a, b) -> {
        int byDepth = Float.compare(list.depth(b), list.depth(a));
        return byDepth != 0 ? byDepth : Integer.compare(a, b);
    };

    /** Stable insertion sort over an index buffer. Item storage is not moved. */
    public static void sort(FlatRenderList list, RenderOrdering ordering, int[] indices, int count) {
        if (ordering == null) {
            throw new IllegalArgumentException("ordering");
        }
        for (int i = 1; i < count; i++) {
            int item = indices[i];
            int j = i - 1;
            while (j >= 0 && ordering.compare(list, indices[j], item) > 0) {
                indices[j + 1] = indices[j];
                j--;
            }
            indices[j + 1] = item;
        }
    }
}
