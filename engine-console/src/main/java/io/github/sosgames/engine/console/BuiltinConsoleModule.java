package io.github.sosgames.engine.console;

import io.github.sosgames.engine.core.DebugVars;
import io.github.sosgames.engine.core.EngineInfo;
import io.github.sosgames.engine.core.SectionProfiler;

import java.util.List;

/** Commands that ship with the console itself. */
public final class BuiltinConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-console";
    }

    @Override
    public int order() {
        return 0;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new HelpCommand(registry));
        registry.register(new EngineInfoCommand());
        registry.register(new DebugVarsCommand());
        registry.register(new SectionsCommand());
    }

    private static final class HelpCommand implements Command {
        private final CommandRegistry registry;

        HelpCommand(CommandRegistry registry) {
            this.registry = registry;
        }

        @Override
        public String name() {
            return "help";
        }

        @Override
        public String description() {
            return "List registered commands";
        }

        @Override
        public CommandResult execute(List<String> args) {
            Json.Arr commands = Json.arr();
            for (Command command : registry.commands()) {
                commands.add(Json.obj()
                        .put("name", command.name())
                        .put("description", command.description()));
            }
            return CommandResult.ok(Json.obj().put("commands", commands));
        }
    }

    private static final class EngineInfoCommand implements Command {
        @Override
        public String name() {
            return "engine.info";
        }

        @Override
        public String description() {
            return "Engine and libGDX versions";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(Json.obj()
                    .put("name", EngineInfo.name())
                    .put("version", EngineInfo.version())
                    .put("gdx", EngineInfo.gdxVersion()));
        }
    }

    private static final class DebugVarsCommand implements Command {
        @Override
        public String name() {
            return "debug.vars";
        }

        @Override
        public String description() {
            return "Registered debug vars";
        }

        @Override
        public CommandResult execute(List<String> args) {
            DebugVars vars = DebugVars.shared();
            Json.Arr list = Json.arr();
            for (int i = 0; i < vars.size(); i++) {
                String name = vars.nameAt(i);
                list.add(Json.obj()
                        .put("name", name)
                        .put("value", vars.get(name))
                        .put("writable", vars.writable(i)));
            }
            return CommandResult.ok(Json.obj().put("vars", list));
        }
    }

    private static final class SectionsCommand implements Command {
        @Override
        public String name() {
            return "profile.sections";
        }

        @Override
        public String description() {
            return "Section profiler totals";
        }

        @Override
        public CommandResult execute(List<String> args) {
            SectionProfiler profiler = SectionProfiler.shared();
            Json.Arr list = Json.arr();
            for (int i = 0; i < profiler.size(); i++) {
                list.add(Json.obj()
                        .put("name", profiler.name(i))
                        .put("nanos", profiler.nanos(i))
                        .put("calls", profiler.calls(i)));
            }
            return CommandResult.ok(Json.obj()
                    .put("depth", profiler.depth())
                    .put("sections", list));
        }
    }
}
