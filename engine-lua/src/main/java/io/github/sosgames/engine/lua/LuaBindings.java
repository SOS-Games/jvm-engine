package io.github.sosgames.engine.lua;

import java.util.function.Consumer;

/** Allow-list written into one API table. Names are Lua identifiers. */
public interface LuaBindings {
    void function(String name, LuaFunction function);

    void string(String name, String value);

    void number(String name, double value);

    void bool(String name, boolean value);

    /** Nested table, for {@code game.player.health} style APIs. */
    void table(String name, Consumer<LuaBindings> nested);
}
