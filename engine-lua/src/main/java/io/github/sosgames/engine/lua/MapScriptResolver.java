package io.github.sosgames.engine.lua;

import java.util.LinkedHashMap;

/** In-memory modules. Keys are stored with {@link ScriptPaths#canonical(String)}. */
public final class MapScriptResolver implements ScriptResolver {
    private final LinkedHashMap<String, String> sources = new LinkedHashMap<>();

    public MapScriptResolver put(String path, String source) {
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        sources.put(ScriptPaths.canonical(path), source);
        return this;
    }

    @Override
    public String resolve(String path) {
        return sources.get(path);
    }
}
