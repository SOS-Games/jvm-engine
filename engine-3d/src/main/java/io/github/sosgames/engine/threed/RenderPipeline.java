package io.github.sosgames.engine.threed;

import io.github.sosgames.engine.console.Json;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Ordered passes over one flat list. {@link #execute} reuses an internal scratch
 * index buffer and writes into caller-owned output. Not thread-safe.
 */
public final class RenderPipeline {
    private final ArrayList<RenderPass> passes = new ArrayList<>();
    private int[] scratch = new int[16];
    private int[] counts = new int[0];
    private int[] manualCounts = new int[0];
    private boolean[] everSelected = new boolean[0];

    public RenderPipeline add(RenderPass pass) {
        if (pass == null) {
            throw new IllegalArgumentException("pass");
        }
        passes.add(pass);
        counts = Arrays.copyOf(counts, passes.size());
        manualCounts = Arrays.copyOf(manualCounts, passes.size());
        everSelected = Arrays.copyOf(everSelected, passes.size());
        return this;
    }

    /** Items the last {@link #select} for this pass chose. Zero until then. */
    public int selectedCount(int passIndex) {
        return passIndex >= 0 && passIndex < counts.length ? counts[passIndex] : 0;
    }

    /**
     * Records the draw count of a pass that draws outside {@link #select}
     * (a manual pass). {@link #toJson} reports it as the pass's item count
     * when the pass never selects. Allocation-free.
     */
    public void recordDraws(int passIndex, int draws) {
        if (passIndex < 0 || passIndex >= manualCounts.length) {
            throw new IllegalArgumentException("passIndex");
        }
        manualCounts[passIndex] = draws;
    }

    /** Draws the last {@link #recordDraws} for this pass. Zero until then. */
    public int manualCount(int passIndex) {
        return passIndex >= 0 && passIndex < manualCounts.length ? manualCounts[passIndex] : 0;
    }

    public int size() {
        return passes.size();
    }

    public RenderPass get(int index) {
        return passes.get(index);
    }

    /**
     * Writes matching item indices, then sorts them. {@code out.length} must be at least {@code list.size()}.
     */
    public int select(int passIndex, FlatRenderList list, int[] out) {
        RenderPass pass = passes.get(passIndex);
        if (list == null || out == null) {
            throw new IllegalArgumentException("list");
        }
        if (out.length < list.size()) {
            throw new IllegalArgumentException("index buffer must hold the full list");
        }
        int n = 0;
        int size = list.size();
        PassFilter filter = pass.filter();
        for (int i = 0; i < size; i++) {
            if (filter.accept(list, i)) {
                out[n++] = i;
            }
        }
        Orderings.sort(list, pass.ordering(), out, n);
        if (passIndex < counts.length) {
            counts[passIndex] = n;
            everSelected[passIndex] = true;
        }
        return n;
    }

    /**
     * Runs every pass in order. {@code items[k]} is the list index drawn by {@code passIds[k]}.
     * @return the number of draws written
     */
    public int execute(FlatRenderList list, int[] items, int[] passIds) {
        if (list == null || items == null || passIds == null) {
            throw new IllegalArgumentException("buffers");
        }
        if (items.length != passIds.length) {
            throw new IllegalArgumentException("items and passIds length differ");
        }
        ensureScratch(list.size());
        int cursor = 0;
        for (int p = 0; p < passes.size(); p++) {
            int n = select(p, list, scratch);
            for (int i = 0; i < n; i++) {
                if (cursor == items.length) {
                    throw new IllegalArgumentException("output buffer too small");
                }
                items[cursor] = scratch[i];
                passIds[cursor] = p;
                cursor++;
            }
        }
        return cursor;
    }

    public Json.Obj toJson() {
        Json.Arr list = Json.arr();
        for (int i = 0; i < passes.size(); i++) {
            RenderPass pass = passes.get(i);
            list.add(Json.obj()
                    .put("order", i)
                    .put("name", pass.name())
                    .put("target", pass.target())
                    .put("shader", pass.shader())
                    .put("material", pass.materialId())
                    .put("items", everSelected[i] ? counts[i] : manualCounts[i]));
        }
        return Json.obj()
                .put("bound", true)
                .put("count", passes.size())
                .put("passes", list);
    }

    private void ensureScratch(int min) {
        if (min <= scratch.length) {
            return;
        }
        int cap = scratch.length;
        while (cap < min) {
            cap <<= 1;
        }
        scratch = new int[cap];
    }
}
