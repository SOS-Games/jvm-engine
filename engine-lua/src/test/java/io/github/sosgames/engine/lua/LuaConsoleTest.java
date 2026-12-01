package io.github.sosgames.engine.lua;

import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LuaConsoleTest {
    @AfterEach
    void unbind() {
        LuaProbe.bind(null);
    }

    @Test
    void statsAndScriptsWorkWhenNothingIsBound() {
        LuaProbe.bind(null);
        Json.Obj stats = data("lua.stats");
        assertEquals(false, stats.bool("bound"));
        assertEquals(0L, stats.lng("scripts"));
        assertEquals(0L, stats.lng("instructions"));
        assertEquals("Lua 5.2", stats.str("lua"));
        assertEquals("luaj 3.0.1", stats.str("runtime"));

        Json.Obj scripts = data("lua.scripts");
        assertEquals(false, scripts.bool("bound"));
        assertEquals(0, scripts.arr("scripts").size());
    }

    @Test
    void evalReturnsJsonWhenNothingIsBound() {
        LuaProbe.bind(null);
        Json.Obj eval = data("lua.eval", "return", "6*7");
        assertTrue(eval.bool("ok"));
        assertEquals(42L, eval.lng("result"));
        assertEquals("", eval.str("output"));
        assertInstanceOf(Json.Null.class, eval.get("error"));

        Json.Obj printed = data("lua.eval", "print('hi', 2); return 1");
        assertEquals("hi\t2", printed.str("output"));
        assertEquals(1L, printed.lng("result"));

        Json.Obj failed = data("lua.eval", "error('nope')");
        assertEquals(false, failed.bool("ok"));
        assertTrue(failed.str("error").contains("nope"));

        ByteArrayOutputStream missing = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[]{"lua.eval"}, new PrintStream(missing, true, StandardCharsets.UTF_8));
        assertEquals(1, code);
        Json.Obj root = (Json.Obj) Json.parse(missing.toString(StandardCharsets.UTF_8).trim());
        assertEquals(false, root.bool("ok"));
        assertEquals("missing code", root.str("error"));
    }

    @Test
    void boundHostIsReportedAndEvalStaysSandboxed() {
        LuaHost host = new LuaHost();
        host.setOutput(LuaOutput.discard());
        host.setInstructionLimit(50_000);
        host.addModule("game", api -> api.function("hp", args -> 8));
        host.load("mod.lua", "x = 1\nfunction onInit() end");
        host.load("bad.lua", "function boom() error('x') end");
        assertThrows(LuaScriptException.class, () -> host.script("bad.lua").call("boom"));
        LuaProbe.bind(host);

        Json.Obj stats = data("lua.stats");
        assertTrue(stats.bool("bound"));
        assertEquals(2L, stats.lng("scripts"));
        assertTrue(stats.lng("instructions") > 0);
        assertEquals(1L, stats.lng("errors"));
        assertEquals(50_000L, stats.lng("instructionLimit"));

        Json.Obj scripts = data("lua.scripts");
        assertEquals(2, scripts.arr("scripts").size());
        Json.Obj first = (Json.Obj) scripts.arr("scripts").get(0);
        assertEquals("mod.lua", first.str("name"));
        assertEquals("ok", first.str("status"));
        Json.Obj second = (Json.Obj) scripts.arr("scripts").get(1);
        assertEquals("bad.lua", second.str("name"));
        assertEquals("error", second.str("status"));
        assertTrue(second.str("error").contains("x"));

        Json.Obj eval = data("lua.eval", "fromEval = 4; return game.hp()");
        assertEquals(8L, eval.lng("result"));
        assertNull(host.script("mod.lua").get("fromEval"));
        Json.Obj blocked = data("lua.eval", "return os.execute");
        assertTrue(blocked.bool("ok"));
        assertInstanceOf(Json.Null.class, blocked.get("result"));
    }

    @Test
    void headlessProcessPrintsEvalJson() throws Exception {
        Process process = new ProcessBuilder(
                "java",
                "-cp",
                System.getProperty("java.class.path"),
                "io.github.sosgames.engine.console.HeadlessCli",
                "lua.eval",
                "return",
                "6*7")
                .redirectErrorStream(true)
                .start();
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(finished, output);
        assertEquals(0, process.exitValue(), output);
        Json.Obj root = (Json.Obj) Json.parse(output.trim());
        assertEquals("lua.eval", root.str("command"));
        assertEquals(42L, root.obj("data").lng("result"));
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
