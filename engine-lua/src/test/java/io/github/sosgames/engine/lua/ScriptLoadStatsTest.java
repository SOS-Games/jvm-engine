package io.github.sosgames.engine.lua;

import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptLoadStatsTest {
    @AfterEach
    void unbind() {
        LuaProbe.bind(null);
    }

    @Test
    void instancesGroupByPathWithCacheHitMiss() {
        LuaHost host = new LuaHost();
        host.setOutput(LuaOutput.discard());
        host.load("inst/a", "scripts/shared.lua", "function onInit() end", List.of());
        host.load("inst/b", "scripts/shared.lua", "function onInit() end", List.of());
        host.load("inst/c", "scripts/other.lua", "function onInit() end", List.of());

        ScriptLoadStats stats = host.loadStats();
        assertEquals(3, stats.instances());
        assertEquals(2, stats.uniquePaths());
        assertEquals(1, stats.cacheHits());
        assertEquals(2, stats.cacheMisses());

        ScriptLoadStats.PathStats shared = stats.paths().get(0);
        assertEquals("scripts/shared.lua", shared.path());
        assertEquals(2, shared.instances());
        assertEquals(1, shared.cacheHits());
        assertEquals(1, shared.cacheMisses());
        assertEquals("scripts/shared.lua", host.script("inst/a").path());

        LuaProbe.bind(host);
        Json.Obj scripts = data("lua.scripts");
        assertEquals(2L, scripts.lng("uniqueScripts"));
        assertEquals(3L, scripts.lng("instances"));
        assertEquals(1L, scripts.lng("cacheHits"));
        assertEquals(2L, scripts.lng("cacheMisses"));

        Json.Obj startup = data("lua.startup", "1");
        assertEquals(1, startup.arr("slowest").size());
        assertTrue(((Json.Num) startup.get("totalMs")).asDouble() >= 0);
    }

    @Test
    void profilerGatesRuntimeRowsAndErrorsRing() {
        LuaHost host = new LuaHost();
        host.setOutput(LuaOutput.discard());
        host.load("s.lua", "function boom() error('bang') end");
        LuaProbe.bind(host);

        // Profiler off: no runtime rows, clean enabled:false report.
        assertThrows(LuaScriptException.class, () -> host.script("s.lua").call("boom"));
        assertTrue(host.loadStats().runtime().isEmpty());
        Json.Obj off = data("lua.profile");
        assertEquals(false, off.bool("enabled"));
        assertEquals(0, off.arr("scripts").size());

        // Error ring captured the failure with its path.
        Json.Obj errors = data("lua.errors");
        assertEquals(1, errors.arr("errors").size());
        Json.Obj first = (Json.Obj) errors.arr("errors").get(0);
        assertEquals("s.lua", first.str("path"));
        assertTrue(first.str("message").contains("bang"));

        // Profiler on: calls accumulate per path.
        host.setProfilerEnabled(true);
        assertThrows(LuaScriptException.class, () -> host.script("s.lua").call("boom"));
        assertThrows(LuaScriptException.class, () -> host.script("s.lua").call("boom"));
        Json.Obj on = data("lua.profile");
        assertEquals(true, on.bool("enabled"));
        assertEquals(1, on.arr("scripts").size());
        Json.Obj row = (Json.Obj) on.arr("scripts").get(0);
        assertEquals("s.lua", row.str("path"));
        assertEquals(2L, row.lng("calls"));
        assertEquals(2L, row.lng("errors"));
        assertTrue(((Json.Num) row.get("totalMs")).asDouble() >= 0);
        assertFalse(host.loadStats().errors().isEmpty());
    }

    @Test
    void commandsReportCleanlyWhenUnbound() {
        LuaProbe.bind(null);
        assertEquals(false, data("lua.startup").bool("bound"));
        assertEquals(false, data("lua.profile").bool("enabled"));
        assertEquals(0, data("lua.errors").arr("errors").size());
    }

    @Test
    void errorRingIsBounded() {
        ScriptLoadStats stats = new ScriptLoadStats();
        for (int i = 0; i < 200; i++) {
            stats.recordError("s" + i, "p.lua", "m" + i, i);
        }
        assertEquals(64, stats.errors().size());
        assertEquals("m199", stats.errors().get(0).message());
    }

    private static Json.Obj data(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8));
        String text = out.toString(StandardCharsets.UTF_8).trim();
        Json.Obj root = (Json.Obj) Json.parse(text);
        assertEquals(0, code, text);
        assertTrue(root.bool("ok"), text);
        return root.obj("data");
    }
}
