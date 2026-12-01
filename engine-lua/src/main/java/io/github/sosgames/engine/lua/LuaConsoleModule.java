package io.github.sosgames.engine.lua;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;

import java.util.List;

public final class LuaConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-lua";
    }

    @Override
    public int order() {
        return 15;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new StatsCommand());
        registry.register(new ScriptsCommand());
        registry.register(new EvalCommand());
    }

    static Json.Obj stats(LuaHost host) {
        Json.Obj obj = Json.obj()
                .put("bound", host != null)
                .put("lua", "Lua 5.2")
                .put("runtime", "luaj 3.0.1")
                .put("scripts", host == null ? 0 : host.scriptCount())
                .put("instructions", host == null ? 0 : host.instructions())
                .put("errors", host == null ? 0 : host.errors());
        obj.put("instructionLimit", host == null ? 0 : host.instructionLimit());
        obj.put("timeoutMillis", host == null ? 0 : host.timeoutMillis());
        return obj;
    }

    static Json.Obj scripts(LuaHost host) {
        Json.Arr list = Json.arr();
        if (host != null) {
            for (LuaScript script : host.scripts()) {
                list.add(Json.obj()
                        .put("name", script.name())
                        .put("status", script.status())
                        .put("instructions", script.instructions())
                        .put("errors", script.errors())
                        .put("error", script.lastError()));
            }
        }
        return Json.obj()
                .put("bound", host != null)
                .put("scripts", list);
    }

    static Json.Obj eval(LuaResult result) {
        Object first = result.values().isEmpty() ? null : result.values().get(0);
        Json.Obj obj = Json.obj()
                .put("ok", result.ok())
                .put("result", LuaValues.json(first))
                .put("results", LuaValues.json(result.values()))
                .put("output", result.output() == null ? "" : result.output())
                .put("instructions", result.instructions());
        if (result.ok()) {
            obj.put("error", Json.nul());
        } else {
            obj.put("error", result.error() == null ? "" : result.error());
            obj.put("line", result.line());
        }
        return obj;
    }

    private static final class StatsCommand implements Command {
        @Override
        public String name() {
            return "lua.stats";
        }

        @Override
        public String description() {
            return "Loaded scripts, instruction counts, and errors";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(stats(LuaProbe.host()));
        }
    }

    private static final class ScriptsCommand implements Command {
        @Override
        public String name() {
            return "lua.scripts";
        }

        @Override
        public String description() {
            return "Loaded scripts and their status";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(scripts(LuaProbe.host()));
        }
    }

    private static final class EvalCommand implements Command {
        @Override
        public String name() {
            return "lua.eval";
        }

        @Override
        public String description() {
            return "Evaluate a sandboxed Lua snippet";
        }

        @Override
        public CommandResult execute(List<String> args) {
            String code = String.join(" ", args).trim();
            if (code.isEmpty()) {
                return CommandResult.fail("missing code");
            }
            LuaHost host = LuaProbe.host();
            if (host == null) {
                host = new LuaHost();
                host.setOutput(LuaOutput.discard());
            }
            return CommandResult.ok(eval(host.tryEval(code)));
        }
    }
}
