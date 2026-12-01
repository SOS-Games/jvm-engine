package io.github.sosgames.engine.lua;

import java.util.List;

/** One sandboxed evaluation that captured its own output instead of throwing. */
public record LuaResult(
        boolean ok,
        List<Object> values,
        String output,
        String error,
        long instructions,
        int line) {
}
