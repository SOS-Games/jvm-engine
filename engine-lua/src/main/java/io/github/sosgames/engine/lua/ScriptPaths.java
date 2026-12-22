package io.github.sosgames.engine.lua;

/**
 * Virtual script paths. Rejects traversal, absolute paths, and backslashes before a resolver sees them.
 */
public final class ScriptPaths {
    private ScriptPaths() {
    }

    /** Module name {@code a.b} or {@code a/b.lua} becomes {@code a/b.lua}. */
    public static String canonical(String module) {
        check(module);
        String base = module;
        if (base.endsWith(".lua")) {
            base = base.substring(0, base.length() - 4);
        }
        base = base.replace('.', '/');
        if (base.isEmpty()) {
            throw invalid();
        }
        String[] parts = base.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.equals(".")) {
                throw invalid();
            }
        }
        return base + ".lua";
    }

    /** {@code a/b.lua} becomes {@code a/b/init.lua} (the folder-module fallback). */
    public static String initFallback(String canonicalPath) {
        if (canonicalPath != null && canonicalPath.endsWith(".lua")) {
            return canonicalPath.substring(0, canonicalPath.length() - 4) + "/init.lua";
        }
        return canonicalPath;
    }

    public static void check(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("script name");
        }
        if (name.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("backslashes are not allowed");
        }
        if (name.charAt(0) == '/' || name.indexOf(':') >= 0) {
            throw new IllegalArgumentException("absolute paths are not allowed");
        }
        if (name.contains("..")) {
            throw new IllegalArgumentException("path escapes the script root");
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                throw invalid();
            }
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("invalid script path");
    }
}
