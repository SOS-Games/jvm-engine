package io.github.sosgames.engine.console;

import io.github.sosgames.engine.core.DebugVars;
import io.github.sosgames.engine.core.EngineInfo;
import io.github.sosgames.engine.core.SectionProfiler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandRegistryTest {
    @AfterEach
    void clearSharedVars() {
        DebugVars.shared().clear();
        SectionProfiler.shared().reset();
    }

    @Test
    void registersAndRunsACommand() {
        CommandRegistry registry = boot();
        CommandRegistry.Response response = registry.execute("echo \"hi there\"");
        assertTrue(response.ok());
        Json.Obj root = (Json.Obj) Json.parse(response.json());
        assertTrue(root.bool("ok"));
        assertEquals("echo", root.str("command"));
        assertEquals("hi there", root.obj("data").str("text"));
    }

    @Test
    void unknownCommandIsJsonError() {
        CommandRegistry registry = boot();
        CommandRegistry.Response response = registry.execute("missing");
        assertFalse(response.ok());
        Json.Obj root = (Json.Obj) Json.parse(response.json());
        assertFalse(root.bool("ok"));
        assertEquals("missing", root.str("command"));
        assertEquals("unknown command: missing", root.str("error"));
        assertFalse(root.has("data"));
    }

    @Test
    void thrownErrorsAndBadQuotesStayInsideJson() {
        CommandRegistry registry = boot();
        Json.Obj boom = (Json.Obj) Json.parse(registry.execute("boom \"bad \\\"quote\\\"\"").json());
        assertFalse(boom.bool("ok"));
        assertEquals("bad \"quote\"", boom.str("error"));

        Json.Obj quote = (Json.Obj) Json.parse(registry.execute("echo \"unterminated").json());
        assertFalse(quote.bool("ok"));
        assertEquals("unterminated quote", quote.str("error"));
    }

    @Test
    void helpListsCommandsAndEngineInfoMatchesTheBuild() {
        CommandRegistry registry = boot();
        Json.Obj help = (Json.Obj) Json.parse(registry.execute("help").json());
        Json.Arr commands = help.obj("data").arr("commands");
        assertTrue(commands.size() >= 4);
        assertEquals("boom", ((Json.Obj) commands.get(0)).str("name"));

        Json.Obj info = (Json.Obj) Json.parse(registry.execute("engine.info").json());
        assertEquals(EngineInfo.name(), info.obj("data").str("name"));
        assertEquals(EngineInfo.version(), info.obj("data").str("version"));
        assertEquals("1.14.0", info.obj("data").str("gdx"));
        assertEquals("jvm-engine", info.obj("data").str("name"));
        assertEquals("0.1.0", info.obj("data").str("version"));
    }

    @Test
    void debugVarsCommandPrintsTheSharedRegistry() {
        DebugVars.shared().register("fps", () -> "60", null);
        CommandRegistry registry = boot();
        Json.Obj data = ((Json.Obj) Json.parse(registry.execute("debug.vars").json())).obj("data");
        Json.Obj var = (Json.Obj) data.arr("vars").get(0);
        assertEquals("fps", var.str("name"));
        assertEquals("60", var.str("value"));
        assertFalse(var.bool("writable"));
    }

    @Test
    void profileSectionsPrintsSharedTotals() {
        SectionProfiler.shared().record("load.cook", 50L);
        CommandRegistry registry = boot();
        Json.Obj data = ((Json.Obj) Json.parse(registry.execute("profile.sections").json())).obj("data");
        assertEquals(0L, data.lng("depth"));
        Json.Arr sections = data.arr("sections");
        Json.Obj section = null;
        for (int i = 0; i < sections.size(); i++) {
            Json.Obj row = (Json.Obj) sections.get(i);
            if ("load.cook".equals(row.str("name"))) {
                section = row;
            }
        }
        assertEquals("load.cook", section.str("name"));
        assertEquals(50L, section.lng("nanos"));
        assertEquals(1L, section.lng("calls"));
    }

    @Test
    void duplicateRegistrationIsRejected() {
        CommandRegistry registry = new CommandRegistry();
        registry.register(new EchoCommand());
        assertThrows(IllegalArgumentException.class, () -> registry.register(new EchoCommand()));
    }

    @Test
    void frameUnboundReportsZeros() {
        io.github.sosgames.engine.core.FrameProbe.bind(null);
        Json.Obj data = ((Json.Obj) Json.parse(boot().execute("debug.frame").json())).obj("data");
        assertFalse(data.bool("bound"));
        assertEquals(60, data.lng("window"));
        assertEquals(0, data.arr("cpu").size());
        assertEquals("", data.obj("worstSection").str("name"));
    }

    @Test
    void frameBoundReportsLastFrameSections() {
        io.github.sosgames.engine.core.FrameTimingCore core =
                new io.github.sosgames.engine.core.FrameTimingCore(
                        new String[] {"update", "render", "frame"}, 2);
        io.github.sosgames.engine.core.FrameProbe.bind(core);
        try {
            core.beginFrame();
            core.recordSectionNs(0, 2_000_000L);
            core.recordSectionNs(1, 5_000_000L);
            core.endFrame();
            Json.Obj data = ((Json.Obj) Json.parse(boot().execute("debug.frame").json())).obj("data");
            assertTrue(data.bool("bound"));
            assertEquals(2, data.arr("cpu").size());
            Json.Obj update = (Json.Obj) data.arr("cpu").get(0);
            assertEquals("update", update.str("name"));
            assertEquals(2.0, ((Json.Num) update.get("ms")).asDouble(), 0.001);
            assertEquals(1, update.lng("calls"));
            assertEquals("render", data.obj("worstSection").str("name"));
        } finally {
            io.github.sosgames.engine.core.FrameProbe.bind(null);
        }
    }

    private static CommandRegistry boot() {
        CommandRegistry registry = new CommandRegistry();
        new BuiltinConsoleModule().register(registry);
        registry.register(new EchoCommand());
        registry.register(new BoomCommand());
        return registry;
    }

    private static final class EchoCommand implements Command {
        @Override
        public String name() {
            return "echo";
        }

        @Override
        public String description() {
            return "Echo the first argument";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(Json.obj().put("text", args.isEmpty() ? "" : args.get(0)));
        }
    }

    private static final class BoomCommand implements Command {
        @Override
        public String name() {
            return "boom";
        }

        @Override
        public String description() {
            return "Throw the first argument";
        }

        @Override
        public CommandResult execute(List<String> args) {
            throw new IllegalStateException(args.get(0));
        }
    }
}
