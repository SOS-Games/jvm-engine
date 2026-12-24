package io.github.sosgames.engine.lua;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
        registry.register(new StartupCommand());
        registry.register(new ProfileCommand());
        registry.register(new ErrorsCommand());
        registry.register(new EvalCommand());
    }

    private static double ms(long nanos) {
        return nanos / 1_000_000.0;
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
                        .put("path", script.path())
                        .put("status", script.status())
                        .put("instructions", script.instructions())
                        .put("errors", script.errors())
                        .put("error", script.lastError()));
            }
        }
        ScriptLoadStats stats = host == null ? null : host.loadStats();
        return Json.obj()
                .put("bound", host != null)
                .put("uniqueScripts", stats == null ? 0 : stats.loadedUniquePaths())
                .put("attemptedPaths", stats == null ? 0 : stats.uniquePaths())
                .put("instances", stats == null ? 0 : stats.instances())
                .put("cacheHits", stats == null ? 0 : stats.cacheHits())
                .put("cacheMisses", stats == null ? 0 : stats.cacheMisses())
                .put("scripts", list);
    }

    static Json.Obj startup(LuaHost host, int limit) {
        Json.Arr slowest = Json.arr();
        long readNs = 0;
        long compileNs = 0;
        long execNs = 0;
        long envNs = 0;
        if (host != null) {
            List<ScriptLoadStats.PathStats> rows = new ArrayList<>(host.loadStats().paths());
            for (ScriptLoadStats.PathStats row : rows) {
                readNs += row.readNs();
                compileNs += row.compileNs();
                execNs += row.execNs();
                envNs += row.envNs();
            }
            rows.sort((a, b) -> Long.compare(b.totalNs(), a.totalNs()));
            for (int i = 0; i < Math.min(limit, rows.size()); i++) {
                ScriptLoadStats.PathStats row = rows.get(i);
                slowest.add(Json.obj()
                        .put("path", row.path())
                        .put("instances", row.instances())
                        .put("cacheHits", row.cacheHits())
                        .put("cacheMisses", row.cacheMisses())
                        .put("readMs", ms(row.readNs()))
                        .put("compileMs", ms(row.compileNs()))
                        .put("execMs", ms(row.execNs()))
                        .put("envMs", ms(row.envNs()))
                        .put("totalMs", ms(row.totalNs()))
                        .put("lastError", row.lastError()));
            }
        }
        ScriptLoadStats stats = host == null ? null : host.loadStats();
        return Json.obj()
                .put("bound", host != null)
                .put("uniqueScripts", stats == null ? 0 : stats.loadedUniquePaths())
                .put("attemptedPaths", stats == null ? 0 : stats.uniquePaths())
                .put("instances", stats == null ? 0 : stats.instances())
                .put("cacheHits", stats == null ? 0 : stats.cacheHits())
                .put("cacheMisses", stats == null ? 0 : stats.cacheMisses())
                .put("readMs", ms(readNs))
                .put("compileMs", ms(compileNs))
                .put("execMs", ms(execNs))
                .put("envMs", ms(envNs))
                .put("totalMs", ms(readNs + compileNs + execNs + envNs))
                .put("slowest", slowest);
    }

    static Json.Obj profile(LuaHost host) {
        Json.Obj obj = Json.obj()
                .put("bound", host != null)
                .put("enabled", host != null && host.isProfilerEnabled());
        Json.Arr list = Json.arr();
        if (host != null && host.isProfilerEnabled()) {
            List<ScriptLoadStats.RuntimeStats> rows = new ArrayList<>(host.loadStats().runtime());
            rows.sort((a, b) -> Long.compare(b.totalNs(), a.totalNs()));
            Map<String, String> lastErrorByPath = new LinkedHashMap<>();
            for (ScriptLoadStats.PathStats path : host.loadStats().paths()) {
                if (path.lastError() != null) {
                    lastErrorByPath.put(path.path(), path.lastError());
                }
            }
            for (ScriptLoadStats.RuntimeStats row : rows) {
                list.add(Json.obj()
                        .put("path", row.path())
                        .put("calls", row.calls())
                        .put("avgMs", row.avgMs())
                        .put("maxMs", ms(row.maxNs()))
                        .put("totalMs", ms(row.totalNs()))
                        .put("avgInstructions", row.avgInstructions())
                        .put("instructions", row.instructions())
                        .put("errors", row.errors())
                        .put("lastError", lastErrorByPath.get(row.path())));
            }
        }
        return obj.put("scripts", list);
    }

    static Json.Obj errors(LuaHost host) {
        Json.Arr list = Json.arr();
        if (host != null) {
            for (ScriptLoadStats.ErrorEntry entry : host.loadStats().errors()) {
                list.add(Json.obj()
                        .put("script", entry.script())
                        .put("path", entry.path())
                        .put("message", entry.message())
                        .put("line", entry.line()));
            }
        }
        return Json.obj()
                .put("bound", host != null)
                .put("errors", list);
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

    private static final class StartupCommand implements Command {
        @Override
        public String name() {
            return "lua.startup";
        }

        @Override
        public String description() {
            return "Load phase totals and slowest scripts (optional count, default 20)";
        }

        @Override
        public CommandResult execute(List<String> args) {
            int limit = 20;
            if (!args.isEmpty()) {
                try {
                    limit = Math.max(1, Math.min(200, Integer.parseInt(args.get(0).trim())));
                } catch (NumberFormatException ex) {
                    return CommandResult.fail("invalid count: " + args.get(0));
                }
            }
            return CommandResult.ok(startup(LuaProbe.host(), limit));
        }
    }

    private static final class ProfileCommand implements Command {
        @Override
        public String name() {
            return "lua.profile";
        }

        @Override
        public String description() {
            return "Per-script runtime calls, ms, instructions, errors (needs profiler on)";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(profile(LuaProbe.host()));
        }
    }

    private static final class ErrorsCommand implements Command {
        @Override
        public String name() {
            return "lua.errors";
        }

        @Override
        public String description() {
            return "Recent script failures with script path and message";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(errors(LuaProbe.host()));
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
