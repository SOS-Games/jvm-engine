package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.lua.ScriptResolver;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link ScriptResolver} that reads Lua modules from a {@link LayeredVfs}.
 * {@code require} paths are already canonical ({@code a/b.lua}). Each root is
 * prepended, so a root of {@code scripts} loads {@code scripts/a/b.lua}.
 * Roots are tried in order. The join is normalized again and must stay under
 * that root.
 */
public final class VfsScriptResolver implements ScriptResolver {
    private final LayeredVfs vfs;
    private final List<String> roots;

    public VfsScriptResolver(LayeredVfs vfs, String... roots) {
        if (vfs == null) {
            throw new IllegalArgumentException("vfs");
        }
        ArrayList<String> list = new ArrayList<>();
        if (roots != null) {
            for (int i = 0; i < roots.length; i++) {
                addRoot(list, roots[i]);
            }
        }
        this.vfs = vfs;
        this.roots = List.copyOf(list);
    }

    public VfsScriptResolver(LayeredVfs vfs, List<String> roots) {
        this(vfs, roots == null ? new String[0] : roots.toArray(String[]::new));
    }

    public List<String> roots() {
        return roots;
    }

    @Override
    public String resolve(String path) {
        VfsPaths.Normal module = VfsPaths.normalize(path);
        if (roots.isEmpty()) {
            return text(module.path());
        }
        for (int i = 0; i < roots.size(); i++) {
            String root = roots.get(i);
            String full = root + "/" + module.path();
            VfsPaths.Normal joined = VfsPaths.normalize(full);
            String rootKey = VfsPaths.key(root);
            if (!joined.key().equals(rootKey) && !joined.key().startsWith(rootKey + "/")) {
                throw new IllegalArgumentException("path escapes the script root");
            }
            if (vfs.exists(joined.path())) {
                return VfsUtf8.decode(vfs.read(joined.path()));
            }
        }
        return null;
    }

    private String text(String path) {
        if (!vfs.exists(path)) {
            return null;
        }
        return VfsUtf8.decode(vfs.read(path));
    }

    private static void addRoot(List<String> roots, String root) {
        if (root == null || root.isBlank()) {
            return;
        }
        String path = VfsPaths.normalize(root).path();
        if (!roots.contains(path)) {
            roots.add(path);
        }
    }
}
