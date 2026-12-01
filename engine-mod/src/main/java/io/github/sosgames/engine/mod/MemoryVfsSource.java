package io.github.sosgames.engine.mod;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;

/** In-memory read-only source. Useful for tests and synthetic mods. A later {@link #put} wins on case fold. */
public final class MemoryVfsSource implements VfsSource {
    private final String id;
    private final String displayName;
    private final PathIndex index = new PathIndex();
    private final LinkedHashMap<String, byte[]> files = new LinkedHashMap<>();
    private boolean closed;

    public MemoryVfsSource(String id, String displayName) {
        this.id = require(id, "id");
        this.displayName = require(displayName, "displayName");
    }

    public MemoryVfsSource put(String path, byte[] data) {
        ensureOpen();
        if (data == null) {
            throw new IllegalArgumentException("data");
        }
        VfsPaths.Normal normal = VfsPaths.normalize(path);
        files.put(normal.key(), data.clone());
        index.add(normal.path());
        return this;
    }

    public MemoryVfsSource putText(String path, String text) {
        if (text == null) {
            throw new IllegalArgumentException("text");
        }
        return put(path, text.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public String type() {
        return "memory";
    }

    @Override
    public List<String> list() {
        ensureOpen();
        return index.list();
    }

    @Override
    public boolean exists(String path) {
        return stored(path) != null;
    }

    @Override
    public InputStream open(String path) {
        byte[] data = stored(path);
        if (data == null) {
            throw VfsException.notFound(VfsPaths.normalize(path).path());
        }
        return new ByteArrayInputStream(data.clone());
    }

    @Override
    public byte[] read(String path) {
        byte[] data = stored(path);
        if (data == null) {
            throw VfsException.notFound(VfsPaths.normalize(path).path());
        }
        return data.clone();
    }

    @Override
    public void close() {
        closed = true;
    }

    private byte[] stored(String path) {
        ensureOpen();
        return files.get(VfsPaths.normalize(path).key());
    }

    private void ensureOpen() {
        if (closed) {
            throw new VfsException("source is closed: " + id);
        }
    }

    private static String require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name);
        }
        return value;
    }
}
