package io.github.sosgames.engine.lua;

import io.github.sosgames.engine.console.Json;

import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Crosses data between Lua and Java. Functions, threads, and userdata stay on their own side. */
final class LuaValues {
    private static final int MAX_DEPTH = 32;

    private LuaValues() {
    }

    static Varargs toVarargs(Object[] args) {
        if (args == null || args.length == 0) {
            return LuaValue.NONE;
        }
        LuaValue[] values = new LuaValue[args.length];
        IdentityHashMap<Object, LuaValue> seen = new IdentityHashMap<>();
        for (int i = 0; i < args.length; i++) {
            values[i] = toLua(args[i], seen, 0);
        }
        return LuaValue.varargsOf(values);
    }

    // Conversions of unchanged maps/lists are memoized by identity:
    // binding installs repeat per script env and would otherwise
    // reconvert the same record stores every time. Identity keys matter:
    // a large stored table hashes and compares over every entry, which
    // costs as much as reconverting it. Weak keys let dropped stores be
    // collected.
    private static final class IdentityWeakKey extends java.lang.ref.WeakReference<Object> {
        private final int hash;

        IdentityWeakKey(Object referent) {
            super(referent);
            this.hash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof IdentityWeakKey that && get() != null && get() == that.get();
        }
    }

    private static final Map<IdentityWeakKey, LuaValue> CONVERTED =
            Collections.synchronizedMap(new WeakHashMap<>());

    static LuaValue toLua(Object value) {
        if (value instanceof Map || value instanceof List) {
            synchronized (CONVERTED) {
                LuaValue cached = CONVERTED.get(new IdentityWeakKey(value));
                if (cached != null) {
                    return cached;
                }
                LuaValue converted = toLua(value, new IdentityHashMap<>(), 0);
                CONVERTED.put(new IdentityWeakKey(value), converted);
                return converted;
            }
        }
        return toLua(value, new IdentityHashMap<>(), 0);
    }

    // Nested maps/lists memoize too: a stored section value (for example a
    // mod's large data table) converts once, then each repeat read returns
    // a shallow copy of the cached table instead of reconverting every
    // entry. The copy keeps top-level mutations script-local; deeper
    // tables stay shared, as they already were for top-level hits.
    private static LuaValue memoGet(Object value) {
        synchronized (CONVERTED) {
            return CONVERTED.get(new IdentityWeakKey(value));
        }
    }

    private static void memoPut(Object value, LuaValue converted) {
        synchronized (CONVERTED) {
            CONVERTED.putIfAbsent(new IdentityWeakKey(value), converted);
        }
    }

    private static LuaValue shallowCopy(LuaValue value) {
        if (!(value instanceof LuaTable table)) {
            return value;
        }
        LuaTable copy = new LuaTable();
        LuaValue[] keys = table.keys();
        for (LuaValue key : keys) {
            copy.rawset(key, table.rawget(key));
        }
        return copy;
    }

    /** Convert a plain value (or pass a {@link LuaValue} through unchanged). */
    public static LuaValue toLuaValue(Object value) {
        return toLua(value);
    }

    static List<Object> fromVarargs(Varargs values) {
        int n = values.narg();
        if (n <= 0) {
            return List.of();
        }
        IdentityHashMap<LuaTable, Object> seen = new IdentityHashMap<>();
        ArrayList<Object> list = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            list.add(fromLua(values.arg(i), seen, 0, false));
        }
        return Collections.unmodifiableList(list);
    }

    static Object fromLua(LuaValue value) {
        return fromLua(value, new IdentityHashMap<>(), 0, false);
    }

    /**
     * Like {@link #fromLua} but functions/userdata/threads nested inside tables become
     * type-name markers. Used for script return values so a script may return a
     * registration table ({@code {engineHandlers = {onUpdate = function() ... end}}})
     * whose functions stay on the Lua side (dispatched through the raw tables the
     * sandbox keeps) instead of failing the whole load.
     */
    static Object fromLuaTolerant(LuaValue value) {
        return fromLua(value, new IdentityHashMap<>(), 0, true);
    }

    static List<Object> fromVarargsTolerant(Varargs values) {
        int n = values.narg();
        if (n <= 0) {
            return List.of();
        }
        IdentityHashMap<LuaTable, Object> seen = new IdentityHashMap<>();
        ArrayList<Object> list = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            list.add(fromLua(values.arg(i), seen, 0, true));
        }
        return Collections.unmodifiableList(list);
    }

    static Json.Value json(Object value) {
        return json(value, new IdentityHashMap<>(), 0);
    }

    private static LuaValue toLua(Object value, IdentityHashMap<Object, LuaValue> seen, int depth) {
        if (value == null) {
            return LuaValue.NIL;
        }
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("value is nested too deeply");
        }
        if (value instanceof LuaValue lua) {
            return lua;
        }
        if (value instanceof Boolean bool) {
            return LuaValue.valueOf(bool);
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return LuaValue.valueOf(((Number) value).longValue());
        }
        if (value instanceof Number number) {
            double n = number.doubleValue();
            if (!Double.isFinite(n)) {
                throw new IllegalArgumentException("non-finite number");
            }
            return LuaValue.valueOf(n);
        }
        if (value instanceof String text) {
            return LuaValue.valueOf(text);
        }
        if (value instanceof List<?> list) {
            LuaValue hit = memoGet(list);
            if (hit != null) {
                return shallowCopy(hit);
            }
            LuaValue existing = seen.get(list);
            if (existing != null) {
                throw new IllegalArgumentException("cycle in Lua value");
            }
            LuaTable table = new LuaTable();
            seen.put(list, table);
            for (int i = 0; i < list.size(); i++) {
                table.set(i + 1, toLua(list.get(i), seen, depth + 1));
            }
            memoPut(list, table);
            return table;
        }
        if (value instanceof LuaObjectTable objectTable) {
            LuaValue hit = memoGet(objectTable);
            if (hit != null) {
                return shallowCopy(hit);
            }
            LuaValue existing = seen.get(objectTable);
            if (existing != null) {
                throw new IllegalArgumentException("cycle in Lua value");
            }
            LuaTable table = new LuaTable();
            seen.put(objectTable, table);
            for (Map.Entry<String, Object> entry : objectTable.entrySet()) {
                Object field = entry.getValue();
                if (field instanceof LuaFunction function) {
                    table.set(entry.getKey(), Sandbox.toJavaFunction(function));
                } else {
                    table.set(entry.getKey(), toLua(field, seen, depth + 1));
                }
            }
            memoPut(objectTable, table);
            return table;
        }
        if (value instanceof Map<?, ?> map) {
            LuaValue hit = memoGet(map);
            if (hit != null) {
                return shallowCopy(hit);
            }
            LuaValue existing = seen.get(map);
            if (existing != null) {
                throw new IllegalArgumentException("cycle in Lua value");
            }
            LuaTable table = new LuaTable();
            seen.put(map, table);
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                table.set(toLua(entry.getKey(), seen, depth + 1), toLua(entry.getValue(), seen, depth + 1));
            }
            memoPut(map, table);
            return table;
        }
        throw new IllegalArgumentException("cannot cross " + value.getClass().getName() + " into Lua");
    }

    private static Object fromLua(LuaValue value, IdentityHashMap<LuaTable, Object> seen, int depth, boolean tolerant) {
        if (value == null || value.isnil()) {
            return null;
        }
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("value is nested too deeply");
        }
        if (value.isboolean()) {
            return value.toboolean();
        }
        if (value.isnumber()) {
            if (value.isint()) {
                return (long) value.toint();
            }
            double n = value.todouble();
            if (Double.isFinite(n) && n == Math.rint(n) && n >= Long.MIN_VALUE && n <= Long.MAX_VALUE) {
                return (long) n;
            }
            return n;
        }
        if (value.isstring()) {
            return value.tojstring();
        }
        if (value.istable()) {
            LuaTable table = value.checktable();
            Object existing = seen.get(table);
            if (existing != null) {
                throw new IllegalArgumentException("cycle in Lua value");
            }
            if (isSequence(table)) {
                int n = table.length();
                ArrayList<Object> list = new ArrayList<>(n);
                seen.put(table, list);
                for (int i = 1; i <= n; i++) {
                    list.add(fromLua(table.get(i), seen, depth + 1, tolerant));
                }
                return List.copyOf(list);
            }
            LinkedHashMap<String, Object> map = new LinkedHashMap<>();
            seen.put(table, map);
            LuaValue key = LuaValue.NIL;
            while (true) {
                Varargs next = table.next(key);
                if (next.isnil(1)) {
                    break;
                }
                key = next.arg1();
                map.put(key.tojstring(), fromLua(next.arg(2), seen, depth + 1, tolerant));
            }
            return Map.copyOf(map);
        }
        if (tolerant && depth > 0) {
            return "<" + value.typename() + ">";
        }
        throw new IllegalArgumentException("cannot cross " + value.typename() + " into Java");
    }

    private static boolean isSequence(LuaTable table) {
        int n = table.length();
        int count = 0;
        LuaValue key = LuaValue.NIL;
        while (true) {
            Varargs next = table.next(key);
            if (next.isnil(1)) {
                break;
            }
            key = next.arg1();
            count++;
            if (!key.isint()) {
                return false;
            }
            int index = key.toint();
            if (index < 1 || index > n) {
                return false;
            }
        }
        return count == n;
    }

    private static Json.Value json(Object value, IdentityHashMap<Object, Boolean> seen, int depth) {
        if (value == null) {
            return Json.nul();
        }
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("value is nested too deeply");
        }
        if (value instanceof Boolean bool) {
            return Json.obj().put("v", bool).get("v");
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return Json.obj().put("v", ((Number) value).longValue()).get("v");
        }
        if (value instanceof Number number) {
            double n = number.doubleValue();
            if (!Double.isFinite(n)) {
                String text = Double.isNaN(n) ? "nan" : (n > 0 ? "inf" : "-inf");
                return Json.obj().put("v", text).get("v");
            }
            if (n == Math.rint(n) && n >= Long.MIN_VALUE && n <= Long.MAX_VALUE) {
                return Json.obj().put("v", (long) n).get("v");
            }
            return Json.obj().put("v", n).get("v");
        }
        if (value instanceof String text) {
            return Json.obj().put("v", text).get("v");
        }
        if (value instanceof List<?> list) {
            if (seen.containsKey(list)) {
                throw new IllegalArgumentException("cycle in Lua value");
            }
            seen.put(list, Boolean.TRUE);
            Json.Arr arr = Json.arr();
            for (int i = 0; i < list.size(); i++) {
                arr.add(json(list.get(i), seen, depth + 1));
            }
            return arr;
        }
        if (value instanceof Map<?, ?> map) {
            if (seen.containsKey(map)) {
                throw new IllegalArgumentException("cycle in Lua value");
            }
            seen.put(map, Boolean.TRUE);
            Json.Obj obj = Json.obj();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = entry.getKey() == null ? "null" : entry.getKey().toString();
                obj.put(key, json(entry.getValue(), seen, depth + 1));
            }
            return obj;
        }
        return Json.obj().put("v", String.valueOf(value)).get("v");
    }
}
