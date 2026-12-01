package io.github.sosgames.engine.lua;

/** Arguments for one {@link LuaFunction} call. Indexes start at 1. Missing values are nil. */
public interface LuaArgs {
    int count();

    boolean isNil(int index);

    /** False only for nil and false. */
    boolean bool(int index);

    /** Nil is {@code 0}. Any other non-number throws. */
    double number(int index);

    /** Nil is {@code ""}. Numbers are accepted. Other types throw. */
    String string(int index);

    /**
     * Nil, boolean, number, string, list, or map.
     * A Lua array becomes a {@code List}. Any other table becomes a {@code Map} with string keys.
     */
    Object value(int index);
}
