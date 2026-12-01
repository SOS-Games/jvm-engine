package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.console.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Mod descriptor. {@code dependencies} and {@code masters} are one required set:
 * a master is a dependency the game must load first. Ids compare case-insensitively
 * so {@code Morrowind.esm} satisfies a master written {@code morrowind.esm}.
 * <p>
 * {@code jvm-mw} does not need this module to parse {@code openmw.cfg}. It builds
 * one manifest per {@code content=} line and mounts archives itself.
 */
public final class ModManifest {
    private final String id;
    private final String name;
    private final String version;
    private final List<String> dependencies;
    private final List<String> scripts;
    private final String scriptRoot;
    private final boolean enabled;
    private final String fold;

    private ModManifest(
            String id,
            String name,
            String version,
            List<String> dependencies,
            List<String> scripts,
            String scriptRoot,
            boolean enabled) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.dependencies = List.copyOf(dependencies);
        this.scripts = List.copyOf(scripts);
        this.scriptRoot = scriptRoot;
        this.enabled = enabled;
        this.fold = fold(id);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static ModManifest parse(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("manifest");
        }
        Json.Value value = Json.parse(json);
        if (!(value instanceof Json.Obj obj)) {
            throw new IllegalArgumentException("manifest must be an object");
        }
        Builder builder = builder().id(stringField(obj, "id"));
        if (present(obj, "name")) {
            builder.name(stringField(obj, "name"));
        }
        if (present(obj, "version")) {
            builder.version(stringField(obj, "version"));
        }
        if (present(obj, "enabled")) {
            builder.enabled(obj.bool("enabled"));
        }
        if (present(obj, "scriptRoot")) {
            builder.scriptRoot(stringField(obj, "scriptRoot"));
        }
        for (String master : stringList(obj, "masters")) {
            builder.master(master);
        }
        for (String dependency : stringList(obj, "dependencies")) {
            builder.dependency(dependency);
        }
        for (String script : stringList(obj, "scripts")) {
            builder.script(script);
        }
        return builder.build();
    }

    /** Reads {@code mod.json} from a source. Lookup is case-insensitive. */
    public static ModManifest read(VfsSource source) {
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        if (!source.exists("mod.json")) {
            throw new VfsException("mod.json not found in " + source.id());
        }
        return parse(VfsUtf8.decode(source.read("mod.json")));
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String version() {
        return version;
    }

    public List<String> dependencies() {
        return dependencies;
    }

    public List<String> scripts() {
        return scripts;
    }

    /** {@code null} when the mod has no private script root. */
    public String scriptRoot() {
        return scriptRoot;
    }

    public boolean enabled() {
        return enabled;
    }

    public String fold() {
        return fold;
    }

    public static String fold(String id) {
        return checkId(id).toLowerCase(Locale.ROOT);
    }

    public static boolean sameId(String left, String right) {
        return fold(left).equals(fold(right));
    }

    static String checkId(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("mod id");
        }
        String trimmed = id.trim();
        if (trimmed.contains("..") || trimmed.indexOf('\\') >= 0 || trimmed.indexOf(':') >= 0) {
            throw new IllegalArgumentException("invalid mod id");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                throw new IllegalArgumentException("invalid mod id");
            }
        }
        return trimmed;
    }

    private static boolean present(Json.Obj obj, String key) {
        if (!obj.has(key)) {
            return false;
        }
        return !(obj.get(key) instanceof Json.Null);
    }

    private static String stringField(Json.Obj obj, String key) {
        Json.Value value = obj.get(key);
        if (!(value instanceof Json.Str)) {
            throw new IllegalArgumentException(key + " must be a string");
        }
        return obj.str(key);
    }

    private static List<String> stringList(Json.Obj obj, String key) {
        if (!present(obj, key)) {
            return List.of();
        }
        Json.Value value = obj.get(key);
        if (!(value instanceof Json.Arr arr)) {
            throw new IllegalArgumentException(key + " must be an array");
        }
        ArrayList<String> list = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            if (!(arr.get(i) instanceof Json.Str)) {
                throw new IllegalArgumentException(key + " must contain strings");
            }
            list.add(((Json.Str) arr.get(i)).value());
        }
        return list;
    }

    public static final class Builder {
        private String id;
        private String name;
        private String version;
        private final LinkedHashMap<String, String> dependencies = new LinkedHashMap<>();
        private final ArrayList<String> scripts = new ArrayList<>();
        private String scriptRoot;
        private boolean enabled = true;

        public Builder id(String id) {
            this.id = checkId(id);
            return this;
        }

        public Builder name(String name) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("name");
            }
            this.name = name.trim();
            return this;
        }

        public Builder version(String version) {
            if (version == null || version.isBlank()) {
                throw new IllegalArgumentException("version");
            }
            this.version = version.trim();
            return this;
        }

        public Builder dependency(String dependency) {
            addDependency(dependency);
            return this;
        }

        /** Same set as {@link #dependency(String)}. The name matches Bethesda masters. */
        public Builder master(String master) {
            addDependency(master);
            return this;
        }

        public Builder script(String path) {
            scripts.add(VfsPaths.normalize(path).path());
            return this;
        }

        public Builder scriptRoot(String root) {
            if (root == null || root.isBlank()) {
                throw new IllegalArgumentException("scriptRoot");
            }
            this.scriptRoot = VfsPaths.normalize(root).path();
            return this;
        }

        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public ModManifest build() {
            if (id == null) {
                throw new IllegalArgumentException("mod id");
            }
            return new ModManifest(
                    id,
                    name == null ? id : name,
                    version == null ? "0" : version,
                    new ArrayList<>(dependencies.values()),
                    scripts,
                    scriptRoot,
                    enabled);
        }

        private void addDependency(String dependency) {
            String checked = checkId(dependency);
            dependencies.putIfAbsent(fold(checked), checked);
        }
    }
}
