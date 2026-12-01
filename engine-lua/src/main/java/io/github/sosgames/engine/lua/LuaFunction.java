package io.github.sosgames.engine.lua;

/**
 * One allow-listed Java function. Arguments are 1-based, like Lua.
 * Return null for nil, or a boolean, number, string, {@code List}, or {@code Map}.
 */
@FunctionalInterface
public interface LuaFunction {
    Object apply(LuaArgs args);
}
