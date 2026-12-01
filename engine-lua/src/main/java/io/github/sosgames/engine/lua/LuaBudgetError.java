package io.github.sosgames.engine.lua;

/**
 * Thrown through the interpreter when a script exceeds its budget.
 * This is an {@link Error} so Lua {@code pcall} / {@code xpcall} cannot swallow it and keep looping.
 */
final class LuaBudgetError extends Error {
    final int line;

    LuaBudgetError(String message, int line) {
        super(message);
        this.line = line;
    }
}
