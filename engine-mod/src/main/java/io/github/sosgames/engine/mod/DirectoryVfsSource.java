package io.github.sosgames.engine.mod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Read-only directory tree. Symbolic links are not followed. A file whose real
 * path leaves the root is ignored. A leading slash on a lookup is the virtual
 * root, not the operating-system root, so {@code /etc/passwd} cannot escape.
 */
public final class DirectoryVfsSource implements VfsSource {
    private final String id;
    private final String displayName;
    private final Path root;
    private final PathIndex index = new PathIndex();
    private boolean closed;

    public DirectoryVfsSource(String id, String displayName, Path root) {
        this.id = require(id, "id");
        this.displayName = require(displayName, "displayName");
        if (root == null) {
            throw new IllegalArgumentException("root");
        }
        try {
            this.root = root.toRealPath();
        } catch (IOException ex) {
            throw new VfsException("root " + root + ": " + ex.getMessage(), ex);
        }
        if (!Files.isDirectory(this.root)) {
            throw new VfsException("not a directory: " + root);
        }
        scan();
    }

    public static DirectoryVfsSource open(Path root) {
        if (root == null) {
            throw new IllegalArgumentException("root");
        }
        Path absolute = root.toAbsolutePath().normalize();
        Path fileName = absolute.getFileName();
        String name = fileName == null ? "directory" : fileName.toString();
        return new DirectoryVfsSource(name, name, root);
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
        return "directory";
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
        String stored = stored(path);
        if (stored == null) {
            throw VfsException.notFound(VfsPaths.normalize(path).path());
        }
        Path file = resolve(stored);
        Path real = realInside(file);
        if (real == null) {
            throw new VfsException("path escapes the source root");
        }
        try {
            return Files.newInputStream(real);
        } catch (IOException ex) {
            throw new VfsException("open " + stored + ": " + ex.getMessage(), ex);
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
        closed = true;
    }

    private void scan() {
        ArrayList<String> relative = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> files = walk
                    .filter(path -> !path.equals(root))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .sorted()
                    .toList();
            for (int i = 0; i < files.size(); i++) {
                Path file = files.get(i);
                if (realInside(file) == null) {
                    continue;
                }
                relative.add(root.relativize(file).toString().replace('\\', '/'));
            }
        } catch (IOException ex) {
            throw new VfsException("list " + root + ": " + ex.getMessage(), ex);
        }
        relative.sort(Comparator.naturalOrder());
        for (int i = 0; i < relative.size(); i++) {
            index.add(relative.get(i));
        }
    }

    private String stored(String path) {
        ensureOpen();
        return index.display(path);
    }

    private Path resolve(String stored) {
        Path file = root;
        int start = 0;
        for (int i = 0; i <= stored.length(); i++) {
            if (i == stored.length() || stored.charAt(i) == '/') {
                if (i > start) {
                    file = file.resolve(stored.substring(start, i));
                }
                start = i + 1;
            }
        }
        return file.normalize();
    }

    private Path realInside(Path file) {
        try {
            Path real = file.toRealPath();
            if (!real.startsWith(root)) {
                return null;
            }
            return real;
        } catch (IOException ex) {
            return null;
        }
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
