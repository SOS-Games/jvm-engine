package io.github.sosgames.engine.lua;

import java.util.LinkedHashMap;

/**
 * A data table whose values may also be {@link LuaFunction}s. Converted
 * by {@link LuaValues#toLua} into a Lua table with plain data fields and
 * callable fields (OpenMW userdata-with-methods shape, for example
 * storage sections: data fields plus get/set/setLifeTime methods).
 * Plain {@link java.util.Map} stays data-only and rejects functions.
 */
public final class LuaObjectTable extends LinkedHashMap<String, Object> {
    private static final long serialVersionUID = 1L;
}
