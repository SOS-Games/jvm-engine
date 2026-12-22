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

    /**
     * Plain-data entry under an arbitrary string key (no identifier rule),
     * for record stores keyed by record id ({@code races["Dark Elf"]}).
     * The value must be data only (nil/boolean/number/string/List/Map);
     * nested lists and maps convert recursively.
     */
    void entry(String name, Object value);
}
