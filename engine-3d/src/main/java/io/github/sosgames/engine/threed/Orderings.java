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

    /**
     * Sorts an index buffer in place. Insertion sort for short runs, quicksort
     * above them, so a thousand-item pass stays off the quadratic path. Item
     * storage is not moved. Orderings with an index tiebreak (all built-ins)
     * fully determine the result either way.
     */
    public static void sort(FlatRenderList list, RenderOrdering ordering, int[] indices, int count) {
        if (ordering == null) {
            throw new IllegalArgumentException("ordering");
        }
        if (count <= 32) {
            insertion(list, ordering, indices, 0, count);
            return;
        }
        quick(list, ordering, indices, 0, count - 1);
    }

    private static void insertion(FlatRenderList list, RenderOrdering ordering, int[] indices, int lo, int hiExclusive) {
        for (int i = lo + 1; i < hiExclusive; i++) {
            int item = indices[i];
            int j = i - 1;
            while (j >= lo && ordering.compare(list, indices[j], item) > 0) {
                indices[j + 1] = indices[j];
                j--;
            }
            indices[j + 1] = item;
        }
    }

    private static void quick(FlatRenderList list, RenderOrdering ordering, int[] indices, int lo, int hi) {
        while (hi - lo > 32) {
            int mid = (lo + hi) >>> 1;
            int pivot = medianOfThree(list, ordering, indices, lo, mid, hi);
            int i = lo;
            int j = hi;
            while (true) {
                while (ordering.compare(list, indices[i], pivot) < 0) {
                    i++;
                }
                while (ordering.compare(list, indices[j], pivot) > 0) {
                    j--;
                }
                if (i >= j) {
                    break;
                }
                int tmp = indices[i];
                indices[i] = indices[j];
                indices[j] = tmp;
                i++;
                j--;
            }
            // Recurse on the smaller side so stack depth stays logarithmic.
            if (j - lo < hi - (j + 1)) {
                quick(list, ordering, indices, lo, j);
                lo = j + 1;
            } else {
                quick(list, ordering, indices, j + 1, hi);
                hi = j;
            }
        }
        insertion(list, ordering, indices, lo, hi + 1);
    }

    private static int medianOfThree(FlatRenderList list, RenderOrdering ordering, int[] indices, int a, int b, int c) {
        int x = indices[a];
        int y = indices[b];
        int z = indices[c];
        if (ordering.compare(list, x, y) > 0) {
            int t = x;
            x = y;
            y = t;
        }
        if (ordering.compare(list, y, z) > 0) {
            int t = y;
            y = z;
            z = t;
        }
        return ordering.compare(list, x, y) > 0 ? x : y;
    }
}
