package io.github.sosgames.engine.mod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Read-only {@code .zip} archive. Entries that fail path normalization, including {@code ..}, reject the archive. */
public final class ZipVfsSource implements VfsSource {
    private final String id;
    private final String displayName;
    private final ZipFile zip;
    private final PathIndex index = new PathIndex();
    private final LinkedHashMap<String, String> entryNames = new LinkedHashMap<>();
    private boolean closed;

    public ZipVfsSource(String id, String displayName, Path file) {
        this.id = require(id, "id");
        this.displayName = require(displayName, "displayName");
        if (file == null) {
            throw new IllegalArgumentException("file");
        }
        ZipFile opened = openZip(file);
        try {
            indexEntries(opened);
        } catch (RuntimeException ex) {
            closeQuiet(opened, ex);
            throw ex;
        }
        this.zip = opened;
    }

    public static ZipVfsSource open(Path file) {
        if (file == null) {
            throw new IllegalArgumentException("file");
        }
        Path fileName = file.toAbsolutePath().normalize().getFileName();
        String name = fileName == null ? "zip" : fileName.toString();
        return new ZipVfsSource(name, name, file);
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
        return "zip";
    }

    @Override
    public List<String> list() {
        ensureOpen();
        return index.list();
    }

    @Override
    public boolean exists(String path) {
        return entry(path) != null;
    }

    @Override
    public InputStream open(String path) {
        String name = entry(path);
        if (name == null) {
            throw VfsException.notFound(VfsPaths.normalize(path).path());
        }
        ZipEntry zipEntry = zip.getEntry(name);
        if (zipEntry == null) {
            throw VfsException.notFound(VfsPaths.normalize(path).path());
        }
        try {
            InputStream in = zip.getInputStream(zipEntry);
            if (in == null) {
                throw VfsException.notFound(VfsPaths.normalize(path).path());
            }
            return in;
        } catch (IOException ex) {
            throw new VfsException("open " + name + ": " + ex.getMessage(), ex);
        }
    }

    @Override
    public byte[] read(String path) {
        try (InputStream in = open(path)) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new VfsException("read " + path + ": " + ex.getMessage(), ex);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            zip.close();
        } catch (IOException ex) {
            throw new VfsException("close " + id + ": " + ex.getMessage(), ex);
        }
    }

    private void indexEntries(ZipFile opened) {
        ArrayList<ZipEntry> files = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = opened.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (!entry.isDirectory()) {
                files.add(entry);
            }
        }
        files.sort(Comparator.comparing(ZipEntry::getName));
        for (int i = 0; i < files.size(); i++) {
            ZipEntry entry = files.get(i);
            VfsPaths.Normal normal = VfsPaths.normalize(entry.getName());
            index.add(normal.path());
            entryNames.put(normal.key(), entry.getName());
        }
    }

    private String entry(String path) {
        ensureOpen();
        VfsPaths.Normal normal = VfsPaths.normalize(path);
        if (index.display(normal.path()) == null) {
            return null;
        }
        return entryNames.get(normal.key());
    }

    private void ensureOpen() {
        if (closed) {
            throw new VfsException("source is closed: " + id);
        }
    }

    private static ZipFile openZip(Path file) {
        try {
            return new ZipFile(file.toFile(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new VfsException("open " + file + ": " + ex.getMessage(), ex);
        }
    }

    private static void closeQuiet(ZipFile opened, RuntimeException failure) {
        try {
            opened.close();
        } catch (IOException ex) {
            failure.addSuppressed(ex);
        }
    }

    private static String require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name);
        }
        return value;
    }
}
