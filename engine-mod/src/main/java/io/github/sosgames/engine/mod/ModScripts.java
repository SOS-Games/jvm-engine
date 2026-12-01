package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.lua.LuaHost;
import io.github.sosgames.engine.lua.LuaScript;
import io.github.sosgames.engine.lua.ScriptPaths;

import java.util.ArrayList;
import java.util.List;

/**
 * Loads enabled mods' entry scripts in load order. Each mod gets its own
 * sandboxed environment on the given {@link LuaHost}. Entry scripts of one mod
 * share that environment; another mod does not.
 * <p>
 * {@code require} reads the layered VFS. The shared prefix (default {@code scripts})
 * is searched first, then each enabled mod's {@link ModManifest#scriptRoot()} from
 * last to first. A later layer that ships the same path wins before any script runs,
 * so an earlier mod's {@code require} sees the override.
 * After a mod's entries have run, {@code onInit} is called when that global exists.
 * The first failure stops the sequence. Scripts that already loaded stay on the host.
 */
public final class ModScripts {
    public static final String DEFAULT_ROOT = "scripts";

    private ModScripts() {
    }

    public static List<ModRun> run(ModHost host, LuaHost lua) {
        return run(host, lua, DEFAULT_ROOT);
    }

    public static List<ModRun> run(ModHost host, LuaHost lua, String prefix) {
        if (host == null) {
            throw new IllegalArgumentException("host");
        }
        if (lua == null) {
            throw new IllegalArgumentException("lua");
        }
        LayeredVfs vfs = host.vfs();
        lua.setResolver(new VfsScriptResolver(vfs, roots(host, prefix)));
        ArrayList<ModRun> runs = new ArrayList<>();
        int fallback = 0;
        for (ModEntry entry : host.enabled()) {
            List<String> scripts = entry.manifest().scripts();
            if (scripts.isEmpty()) {
                continue;
            }
            String modId = entry.manifest().id();
            String environment = environmentName(modId, fallback);
            if (!environment.equals(modId + "/mod.lua")) {
                fallback++;
            }
            LuaScript loaded = null;
            for (int i = 0; i < scripts.size(); i++) {
                String path = entryPath(entry.manifest(), scripts.get(i));
                VfsHit hit = vfs.resolve(path);
                if (hit == null) {
                    throw new VfsException("script not found: " + path + " (" + modId + ")");
                }
                String source = VfsUtf8.decode(vfs.read(path));
                List<Object> returns;
                if (loaded == null) {
                    loaded = lua.load(environment, source);
                    returns = loaded.returns();
                } else {
                    returns = loaded.eval(source);
                }
                runs.add(new ModRun(modId, path, environment, hit.sourceId(), hit.path(), returns, loaded));
            }
            if (loaded != null && loaded.has("onInit")) {
                loaded.call("onInit");
            }
        }
        return List.copyOf(runs);
    }

    static String entryPath(ModManifest manifest, String script) {
        String path = VfsPaths.normalize(script).path();
        String root = manifest.scriptRoot();
        if (root == null || path.equals(root) || path.startsWith(root + "/")) {
            return path;
        }
        return VfsPaths.normalize(root + "/" + path).path();
    }

    private static List<String> roots(ModHost host, String prefix) {
        ArrayList<String> roots = new ArrayList<>();
        if (prefix != null && !prefix.isBlank()) {
            roots.add(prefix);
        }
        List<ModEntry> enabled = host.enabled();
        for (int i = enabled.size() - 1; i >= 0; i--) {
            String root = enabled.get(i).manifest().scriptRoot();
            if (root != null) {
                roots.add(root);
            }
        }
        return roots;
    }

    private static String environmentName(String modId, int fallback) {
        String candidate = modId + "/mod.lua";
        try {
            ScriptPaths.check(candidate);
            return candidate;
        } catch (IllegalArgumentException ex) {
            return "mod-entry-" + fallback + ".lua";
        }
    }
}
