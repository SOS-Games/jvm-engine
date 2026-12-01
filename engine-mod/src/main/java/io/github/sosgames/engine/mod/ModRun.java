package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.lua.LuaScript;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One entry script after {@link ModScripts#run}. Scripts from the same mod share {@link #lua()}. */
public record ModRun(
        String modId,
        String path,
        String script,
        String sourceId,
        String originalPath,
        List<Object> returns,
        LuaScript lua) {
    public ModRun {
        if (modId == null || path == null || script == null || sourceId == null || originalPath == null || lua == null) {
            throw new IllegalArgumentException("run");
        }
        if (returns == null) {
            returns = List.of();
        } else {
            returns = Collections.unmodifiableList(new ArrayList<>(returns));
        }
    }
}
