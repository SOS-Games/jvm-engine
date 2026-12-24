package io.github.sosgames.engine.lua;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LuaHostTest {
    private static final Set<String> GLOBALS = Set.of(
            "_G", "_VERSION", "assert", "bit32", "collectgarbage", "error", "getmetatable",
            "ipairs", "load", "loadstring", "math", "next", "os", "package", "pairs", "pcall",
            "print", "rawequal", "rawget", "rawlen", "rawset", "require", "select", "setmetatable",
            "string", "table", "tonumber", "tostring", "type", "xpcall");

    @Test
    void globalsAreOnlyTheSandboxAllowList() {
        String joined = (String) run("return (function()\n"
                + "  local names = {}\n"
                + "  for k in pairs(_G) do names[#names + 1] = k end\n"
                + "  table.sort(names)\n"
                + "  return table.concat(names, ',')\n"
                + "end)()");
        assertEquals(GLOBALS, new HashSet<>(List.of(joined.split(","))));
    }

    @Test
    void sandboxBlocksUnsafeLibrariesAndOsEscapes() {
        List<Object> values = runAll("return io, debug, dofile, loadfile, luajava, coroutine, "
                + "package.loadlib, package.searchers, package.path, "
                + "os.execute, os.remove, os.rename, os.getenv, os.exit, os.tmpname, os.date, os.setlocale, os.difftime");
        assertEquals(18, values.size());
        for (Object value : values) {
            assertNull(value);
        }
        List<Object> clock = runAll("return type(os.clock()), type(os.time()), os.clock() >= 0, os.time() > 0");
        assertEquals("number", clock.get(0));
        assertEquals("number", clock.get(1));
        assertEquals(true, clock.get(2));
        assertEquals(true, clock.get(3));
        assertThrows(LuaScriptException.class, () -> run("dofile('x')"));
        assertThrows(LuaScriptException.class, () -> run("os.execute('echo hi')"));
    }

    @Test
    void loadRejectsBytecodeAndStillCompilesText() {
        List<Object> values = runAll("""
                local bin = string.char(27, 76, 117, 97, 1, 2, 3)
                local f, err = load(bin, "bin", "b")
                local g, err2 = load(bin, "bin", "bt")
                local h, err3 = loadstring(bin)
                local ok = load("return 40+2")
                return type(f), err, type(g), err2, type(h), err3, ok()
                """);
        assertEquals("nil", values.get(0));
        assertEquals("nil", values.get(2));
        assertEquals("nil", values.get(4));
        assertTrue(String.valueOf(values.get(1)).contains("binary"));
        assertTrue(String.valueOf(values.get(3)).contains("binary"));
        assertTrue(String.valueOf(values.get(5)).contains("binary"));
        assertEquals(42L, asLong(values.get(6)));
        assertNull(run("return string.dump"));
    }

    @Test
    void requireRejectsTraversalAndLoadsVirtualModules() {
        MapScriptResolver resolver = new MapScriptResolver();
        resolver.put("lib.lua", "return { n = 4 }");
        resolver.put("a/b.lua", "return 9");
        resolver.put("secret.lua", "return 'secret'");
        LuaHost host = host();
        host.setResolver(resolver);

        assertEquals(4L, asLong(host.load("main.lua", "return require('lib').n").returns().get(0)));
        assertEquals(9L, asLong(host.load("nested.lua", "return require('a.b')").returns().get(0)));
        assertEquals(9L, asLong(host.load("nested2.lua", "return require('a/b.lua')").returns().get(0)));

        assertPathRejected(host, "return require('../secret')", "escapes");
        assertPathRejected(host, "return require('foo/../../secret')", "escapes");
        assertPathRejected(host, "return require('/secret')", "absolute");
        assertPathRejected(host, "return require('C:/secret')", "absolute");
        assertPathRejected(host, "return require([[..\\secret]])", "backslash");
        LuaScriptException missing = assertThrows(LuaScriptException.class,
                () -> host.load("missing.lua", "return require('nope')"));
        assertTrue(missing.getMessage().contains("not found"));
        assertThrows(IllegalArgumentException.class, () -> resolver.put("../x.lua", "return 1"));
    }

    @Test
    void requireDoesNotUsePackageSearchers() {
        LuaHost host = host();
        LuaScriptException ex = assertThrows(LuaScriptException.class, () -> host.load("s.lua", """
                package.path = "/etc/?.lua"
                package.searchers = { function() return function() return 'pwned' end end }
                return require("passwd")
                """));
        assertTrue(ex.getMessage().contains("not found"));
    }

    @Test
    void scriptsDoNotShareGlobalsOrTheStringMetatable() {
        LuaHost host = host();
        host.load("a.lua", "secret = 5\nstring.byte = function() return 0 end");
        assertNull(host.load("b.lua", "return secret").returns().get(0));
        assertEquals(65L, asLong(host.load("c.lua", "return string.byte('A')").returns().get(0)));
        assertEquals(65L, asLong(host.load("d.lua", "return ('A'):byte()").returns().get(0)));
        assertEquals("string", host.load("e.lua", "return type(getmetatable(''))").returns().get(0));
        assertThrows(LuaScriptException.class, () -> host.load("f.lua",
                "getmetatable('').__index.byte = function() return 0 end"));
        assertEquals(65L, asLong(host.load("g.lua", "return ('A'):byte()").returns().get(0)));
    }

    @Test
    void requiredModulesAreIsolatedPerScript() {
        MapScriptResolver resolver = new MapScriptResolver().put("lib.lua", "ticks = (ticks or 0) + 1\nreturn ticks");
        LuaHost host = host();
        host.setResolver(resolver);
        assertEquals(1L, asLong(host.load("a.lua", "return require('lib')").returns().get(0)));
        assertEquals(1L, asLong(host.load("b.lua", "return require('lib')").returns().get(0)));
        List<Object> twice = host.load("c.lua", "return require('lib'), require('lib')").returns();
        assertEquals(1L, asLong(twice.get(0)));
        assertEquals(1L, asLong(twice.get(1)));
    }

    @Test
    void infiniteLoopStopsAtTheInstructionBudget() {
        LuaHost host = host();
        host.setInstructionLimit(2_000);
        LuaScript script = host.load("spin.lua", "function spin()\nwhile true do end\nend\n");
        long before = script.instructions();
        LuaScriptException ex = assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                assertThrows(LuaScriptException.class, () -> script.call("spin")));
        long delta = script.instructions() - before;
        assertTrue(ex.getMessage().contains("instruction budget exceeded"), ex.getMessage());
        assertEquals("spin.lua", ex.script());
        assertTrue(delta >= 2_000 && delta <= 2_008, "delta=" + delta);
        assertEquals("error", script.status());
    }

    @Test
    void pcallCannotSwallowTheInstructionBudget() {
        LuaHost host = host();
        host.setInstructionLimit(4_000);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            LuaScriptException ex = assertThrows(LuaScriptException.class, () -> host.load("loop.lua",
                    "while true do pcall(function() while true do end end) end"));
            assertTrue(ex.getMessage().contains("instruction budget exceeded"), ex.getMessage());
        });
    }

    @Test
    void timeoutStopsARunawayScript() {
        LuaHost host = host();
        host.setInstructionLimit(200_000_000L);
        host.setTimeoutMillis(30);
        LuaScriptException ex = assertTimeoutPreemptively(Duration.ofSeconds(4), () ->
                assertThrows(LuaScriptException.class, () -> host.load("timeout.lua", "while true do end")));
        assertTrue(ex.getMessage().contains("timed out"), ex.getMessage());
    }

    @Test
    void apisEventsErrorsAndReload() {
        List<String> lines = new ArrayList<>();
        LuaHost host = host();
        host.setOutput((script, message) -> lines.add(script + "=" + message));
        host.addModule("game", api -> {
            api.function("add", args -> args.number(1) + args.number(2));
            api.table("player", player -> player.function("shout", args -> args.string(1).toUpperCase()));
        });
        host.addModule("game.player.extra", api -> api.function("id", args -> 3));
        host.bind("label", args -> "ok");

        LuaScript script = host.load("mod.lua", """
                print("a", 1)
                print("b")
                function onInit()
                  total = game.add(2, 3)
                end
                function onUpdate(dt)
                  total = total + dt
                end
                function onEvent(name)
                  return game.player.shout(name)
                end
                """);
        assertEquals(List.of("mod.lua=a\t1", "mod.lua=b"), lines);
        script.call("onInit");
        assertEquals(5L, asLong(script.get("total")));
        script.call("onUpdate", 1.5);
        assertEquals(6.5, ((Number) script.get("total")).doubleValue(), 1e-9);
        assertEquals("HI", script.call("onEvent", "hi").get(0));
        assertEquals(3L, asLong(script.eval("return game.player.extra.id()").get(0)));
        assertEquals("ok", script.eval("return label()").get(0));
        assertTrue(script.call("missing").isEmpty());

        LuaScriptException error = assertThrows(LuaScriptException.class,
                () -> host.load("bad.lua", "local x = 1\nerror('boom')\n"));
        assertEquals("bad.lua", error.script());
        assertEquals(2, error.line());
        assertTrue(error.getMessage().contains("bad.lua"));
        assertTrue(error.getMessage().contains("boom"));

        host.reload("mod.lua", """
                function onEvent(name)
                  return name .. "!"
                end
                """);
        assertNull(script.get("total"));
        assertEquals("yo!", script.call("onEvent", "yo").get(0));
        assertEquals("ok", script.status());

        LuaScriptException reload = assertThrows(LuaScriptException.class,
                () -> host.reload("mod.lua", "function ("));
        assertTrue(reload.getMessage().contains("mod.lua"));
        assertEquals("error", script.status());
        assertFalse(script.lastError().isEmpty());
        assertEquals("yo!", script.call("onEvent", "yo").get(0));
        assertEquals("ok", script.status());
    }

    @Test
    void apiReceivesTablesAndLists() {
        LuaHost host = host();
        host.bind("sum", args -> {
            List<?> list = (List<?>) args.value(1);
            double total = 0;
            for (Object item : list) {
                total += ((Number) item).doubleValue();
            }
            return total;
        });
        host.bind("pair", args -> List.of(args.string(1), args.number(2)));
        assertEquals(6L, asLong(run(host, "sum.lua", "return sum({1, 2, 3})")));
        List<?> pair = (List<?>) host.load("pair.lua", "return pair('a', 2)").returns().get(0);
        assertEquals("a", pair.get(0));
        assertEquals(2L, asLong(pair.get(1)));
    }

    @Test
    void linkedEnvSeesSharedGlobalsThroughPairs() {
        LuaHost host = host();
        host.load("a.lua", "return 1");
        Object found = host.load("b.lua", """
                local has = {}
                for k in pairs(_G) do has[k] = true end
                return has.string and has.package and has._G
                """).returns().get(0);
        assertEquals(true, found);
        assertEquals("function", host.load("c.lua", "return type(string.format)").returns().get(0));
        assertEquals(true, host.load("d.lua", "return _G == _ENV").returns().get(0));
    }

    @Test
    void prototypeCacheHitRunsWithoutSource() {
        LuaHost host = host();
        assertFalse(host.hasCompiled("x.lua"));
        assertThrows(IllegalArgumentException.class, () -> host.load("a.lua", "x.lua", null, List.of()));
        assertEquals(7L, asLong(host.load("a.lua", "x.lua", "return 7", List.of()).returns().get(0)));
        assertTrue(host.hasCompiled("x.lua"));
        assertEquals(7L, asLong(host.load("b.lua", "x.lua", null, List.of()).returns().get(0)));
        assertEquals(1, host.compiledPrototypeCount());
    }

    @Test
    void moduleAddedAfterFirstLoadAppearsInLaterScripts() {
        LuaHost host = host();
        host.load("a.lua", "return 1");
        host.addModule("lateapi", api -> api.function("answer", args -> 42L));
        assertEquals(42L, asLong(host.load("b.lua", "return lateapi.answer()").returns().get(0)));
    }

    @Test
    void nestedConversionIsMemoizedWithScriptLocalTopLevel() {
        java.util.Map<String, Object> nested = new java.util.LinkedHashMap<>();
        nested.put("model", "m.nif");
        java.util.Map<String, Object> outer = new java.util.LinkedHashMap<>();
        outer.put("nif_map", nested);
        // Each sectionObject-style call wraps the stored value in a fresh
        // table; the nested conversion is memoized and shallow-copied.
        // (Distinct marker keys: the memo is a WeakHashMap, so equal wrapper
        // maps would share the top-level conversion.)
        java.util.Map<String, Object> wrap1 = new java.util.LinkedHashMap<>();
        wrap1.put("data", outer);
        wrap1.put("call", 1L);
        java.util.Map<String, Object> wrap2 = new java.util.LinkedHashMap<>();
        wrap2.put("data", outer);
        wrap2.put("call", 2L);
        org.luaj.vm2.LuaValue first = LuaValues.toLuaValue(wrap1);
        org.luaj.vm2.LuaValue second = LuaValues.toLuaValue(wrap2);
        assertEquals("m.nif", second.get("data").get("nif_map").get("model").tojstring());
        // Repeat conversions hand out copies, so top-level writes stay local.
        second.get("data").set("injected", 1L);
        java.util.Map<String, Object> wrap3 = new java.util.LinkedHashMap<>();
        wrap3.put("data", outer);
        wrap3.put("call", 3L);
        org.luaj.vm2.LuaValue third = LuaValues.toLuaValue(wrap3);
        assertTrue(third.get("data").get("injected").isnil());
        assertEquals("m.nif", third.get("data").get("nif_map").get("model").tojstring());
    }

    private static void assertPathRejected(LuaHost host, String source, String snippet) {
        String name = "bad-" + snippet + ".lua";
        LuaScriptException ex = assertThrows(LuaScriptException.class, () -> host.load(name, source));
        assertTrue(ex.getMessage().toLowerCase().contains(snippet), ex.getMessage());
    }

    private static Object run(String source) {
        return run(host(), "t.lua", source);
    }

    private static Object run(LuaHost host, String name, String source) {
        return host.load(name, source).returns().get(0);
    }

    private static List<Object> runAll(String source) {
        return host().load("t.lua", source).returns();
    }

    private static LuaHost host() {
        LuaHost host = new LuaHost();
        host.setOutput(LuaOutput.discard());
        return host;
    }

    private static long asLong(Object value) {
        return ((Number) value).longValue();
    }
}
