package io.github.sosgames.engine.core;

import java.util.HashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Named debug values. A null writer makes the var read-only. */
public final class DebugVars {
    private static final DebugVars SHARED = new DebugVars();

    private final HashMap<String, Integer> index = new HashMap<>();
    private String[] names = new String[8];
    private Supplier<String>[] readers = newReaders(8);
    private Consumer<String>[] writers = newWriters(8);
    private int count;

    public static DebugVars shared() {
        return SHARED;
    }

    public void register(String name, Supplier<String> read, Consumer<String> write) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name");
        }
        if (read == null) {
            throw new IllegalArgumentException("read");
        }
        if (index.containsKey(name)) {
            throw new IllegalArgumentException("duplicate debug var: " + name);
        }
        if (count == names.length) {
            int cap = names.length << 1;
            names = java.util.Arrays.copyOf(names, cap);
            readers = java.util.Arrays.copyOf(readers, cap);
            writers = java.util.Arrays.copyOf(writers, cap);
        }
        names[count] = name;
        readers[count] = read;
        writers[count] = write;
        index.put(name, count);
        count++;
    }

    public int size() {
        return count;
    }

    public String nameAt(int i) {
        return names[check(i)];
    }

    public boolean writable(int i) {
        return writers[check(i)] != null;
    }

    public String get(String name) {
        return readers[lookup(name)].get();
    }

    public void set(String name, String value) {
        Consumer<String> writer = writers[lookup(name)];
        if (writer == null) {
            throw new IllegalStateException("debug var is read-only: " + name);
        }
        writer.accept(value);
    }

    public void clear() {
        index.clear();
        for (int i = 0; i < count; i++) {
            names[i] = null;
            readers[i] = null;
            writers[i] = null;
        }
        count = 0;
    }

    private int lookup(String name) {
        Integer found = name == null ? null : index.get(name);
        if (found == null) {
            throw new IllegalArgumentException("unknown debug var: " + name);
        }
        return found;
    }

    private int check(int i) {
        if (i < 0 || i >= count) {
            throw new IndexOutOfBoundsException("debug var " + i);
        }
        return i;
    }

    @SuppressWarnings("unchecked")
    private static Supplier<String>[] newReaders(int capacity) {
        return (Supplier<String>[]) new Supplier<?>[capacity];
    }

    @SuppressWarnings("unchecked")
    private static Consumer<String>[] newWriters(int capacity) {
        return (Consumer<String>[]) new Consumer<?>[capacity];
    }
}
