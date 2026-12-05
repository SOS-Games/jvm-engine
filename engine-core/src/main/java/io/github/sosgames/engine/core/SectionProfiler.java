package io.github.sosgames.engine.core;

import java.util.HashMap;

/**
 * Debug-only nest of named sections. Totals live in parallel arrays.
 * {@link #record} adds a span that was already timed somewhere else.
 * The first time a name is seen the table may grow. A repeat does not allocate.
 */
public final class SectionProfiler {
    private static final SectionProfiler SHARED = new SectionProfiler();
    private static final int MAX_DEPTH = 32;

    public static SectionProfiler shared() {
        return SHARED;
    }

    private final HashMap<String, Integer> index = new HashMap<>();
    private String[] names = new String[8];
    private long[] nanos = new long[8];
    private int[] calls = new int[8];
    private int sections;

    private final int[] stack = new int[MAX_DEPTH];
    private final long[] started = new long[MAX_DEPTH];
    private int depth;

    public void begin(String name) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("section name");
        }
        if (depth == MAX_DEPTH) {
            throw new IllegalStateException("profiler nest is deeper than " + MAX_DEPTH);
        }
        stack[depth] = index(name);
        started[depth] = System.nanoTime();
        depth++;
    }

    public void end() {
        if (depth == 0) {
            throw new IllegalStateException("profiler underflow");
        }
        depth--;
        int section = stack[depth];
        nanos[section] += System.nanoTime() - started[depth];
        calls[section]++;
    }

    /** Adds a span measured by the caller. {@code section} is a name, not a stack frame. */
    public void record(String section, long nanos) {
        if (section == null || section.isEmpty()) {
            throw new IllegalArgumentException("section name");
        }
        if (nanos < 0L) {
            throw new IllegalArgumentException("nanos");
        }
        record(index(section), nanos);
    }

    /** Adds to a section id from {@link #name}. Does not allocate. */
    public void record(int section, long spanNanos) {
        if (spanNanos < 0L) {
            throw new IllegalArgumentException("nanos");
        }
        int id = check(section);
        nanos[id] += spanNanos;
        calls[id]++;
    }

    public int size() {
        return sections;
    }

    public String name(int section) {
        return names[check(section)];
    }

    public long nanos(int section) {
        return nanos[check(section)];
    }

    public int calls(int section) {
        return calls[check(section)];
    }

    public int depth() {
        return depth;
    }

    public void reset() {
        for (int i = 0; i < sections; i++) {
            nanos[i] = 0L;
            calls[i] = 0;
        }
        depth = 0;
    }

    private int index(String name) {
        Integer existing = index.get(name);
        if (existing != null) {
            return existing;
        }
        if (sections == names.length) {
            int cap = names.length << 1;
            names = java.util.Arrays.copyOf(names, cap);
            nanos = java.util.Arrays.copyOf(nanos, cap);
            calls = java.util.Arrays.copyOf(calls, cap);
        }
        int id = sections++;
        names[id] = name;
        index.put(name, id);
        return id;
    }

    private int check(int section) {
        if (section < 0 || section >= sections) {
            throw new IndexOutOfBoundsException("section " + section);
        }
        return section;
    }
}
