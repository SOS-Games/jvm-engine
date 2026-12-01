package io.github.sosgames.engine.mod;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Ordered {@link VfsSource} layers. A later mount overrides an earlier one for the
 * same case-folded path. This is the OpenMW {@code fallback-archive=} / {@code data=}
 * rule: loose files and later mods win when the game mounts them later.
 * The winning source's original path string is kept for diagnostics.
 * <p>
 * Not thread-safe. Load and debug only; do not walk this from a render loop.
 */
public final class LayeredVfs implements AutoCloseable {
    private final ArrayList<VfsSource> sources = new ArrayList<>();
    private final LinkedHashMap<String, Node> nodes = new LinkedHashMap<>();
    private final boolean owner;
    private boolean closed;

    public LayeredVfs() {
        this(true);
    }

    LayeredVfs(boolean owner) {
        this.owner = owner;
    }

    public LayeredVfs mount(VfsSource source) {
        ensureOpen();
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        List<String> listed = source.list();
        ArrayList<VfsPaths.Normal> paths = new ArrayList<>(listed.size());
        for (int i = 0; i < listed.size(); i++) {
            paths.add(VfsPaths.normalize(listed.get(i)));
        }
        sources.add(source);
        for (int i = 0; i < paths.size(); i++) {
            VfsPaths.Normal normal = paths.get(i);
            Node node = nodes.get(normal.key());
            if (node == null) {
                nodes.put(normal.key(), new Node(normal.key(), normal.path(), source));
            } else {
                node.override(source, normal.path());
            }
        }
        return this;
    }

    public List<VfsSource> sources() {
        ensureOpen();
        return List.copyOf(sources);
    }

    public List<String> list() {
        ensureOpen();
        ArrayList<Node> ordered = new ArrayList<>(nodes.values());
        ordered.sort(Comparator.comparing(node -> node.key));
        ArrayList<String> paths = new ArrayList<>(ordered.size());
        for (int i = 0; i < ordered.size(); i++) {
            paths.add(ordered.get(i).path);
        }
        return List.copyOf(paths);
    }

    /** Paths provided by more than one layer, sorted by case-folded key. */
    public List<VfsHit> conflicts() {
        ensureOpen();
        ArrayList<VfsHit> hits = new ArrayList<>();
        for (Node node : nodes.values()) {
            if (!node.shadowed.isEmpty()) {
                hits.add(node.hit());
            }
        }
        hits.sort(Comparator.comparing(VfsHit::key));
        return List.copyOf(hits);
    }

    /** {@code null} when no layer has the path. Illegal paths throw. */
    public VfsHit resolve(String path) {
        Node node = node(path);
        return node == null ? null : node.hit();
    }

    public boolean exists(String path) {
        return node(path) != null;
    }

    public InputStream open(String path) {
        Node node = required(path);
        return node.source.open(node.path);
    }

    public byte[] read(String path) {
        Node node = required(path);
        return node.source.read(node.path);
    }

    public String readString(String path) {
        return VfsUtf8.decode(read(path));
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (!owner) {
            return;
        }
        for (int i = sources.size() - 1; i >= 0; i--) {
            sources.get(i).close();
        }
    }

    private Node required(String path) {
        Node node = node(path);
        if (node == null) {
            throw VfsException.notFound(VfsPaths.normalize(path).path());
        }
        return node;
    }

    private Node node(String path) {
        ensureOpen();
        return nodes.get(VfsPaths.normalize(path).key());
    }

    private void ensureOpen() {
        if (closed) {
            throw new VfsException("vfs is closed");
        }
    }

    private static final class Node {
        private final String key;
        private String path;
        private VfsSource source;
        private final ArrayList<VfsShadow> shadowed = new ArrayList<>();

        Node(String key, String path, VfsSource source) {
            this.key = key;
            this.path = path;
            this.source = source;
        }

        void override(VfsSource winner, String winnerPath) {
            shadowed.add(new VfsShadow(source.id(), source.displayName(), source.type(), path));
            this.source = winner;
            this.path = winnerPath;
        }

        VfsHit hit() {
            return new VfsHit(key, path, source.id(), source.displayName(), source.type(), shadowed);
        }
    }
}
