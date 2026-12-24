package io.github.sosgames.engine.console;

import io.github.sosgames.engine.core.DebugVars;
import io.github.sosgames.engine.core.EngineInfo;
import io.github.sosgames.engine.core.FrameProbe;
import io.github.sosgames.engine.core.FrameTimingCore;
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
        registry.register(new FrameCommand());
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

    private static final class FrameCommand implements Command {
        @Override
        public String name() {
            return "debug.frame";
        }

        @Override
        public String description() {
            return "Rolling 60-frame timing window (last frame per section)";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describeFrame(FrameProbe.core()));
        }
    }

    /**
     * The rolling window from the bound timing core. Different
     * source from profile.sections: cumulative totals since
     * boot there, last-frame section times here. The frame
     * total section itself is excluded from cpu.
     */
    static Json.Obj describeFrame(FrameTimingCore core) {
        if (core == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("window", FrameTimingCore.WINDOW)
                    .put("fps", 0.0)
                    .put("frameMs", 0.0)
                    .put("frameMaxMs", 0.0)
                    .put("frameP95Ms", 0.0)
                    .put("medianMs", 0.0)
                    .put("worstFrameMs", 0.0)
                    .put("worstSection", Json.obj().put("name", "").put("ms", 0.0))
                    .put("hitchCount33", 0)
                    .put("cpu", Json.arr());
        }
        Json.Arr cpu = Json.arr();
        for (int i = 0; i < core.sectionCount(); i++) {
            if (i == core.frameSection()) {
                continue;
            }
            cpu.add(Json.obj()
                    .put("name", core.sectionName(i))
                    .put("ms", core.sectionMs(i))
                    .put("calls", core.lastSectionCalls(i)));
        }
        int worst = core.worstFattestIndex();
        return Json.obj()
                .put("bound", true)
                .put("window", core.windowSize())
                .put("fps", core.fps())
                .put("frameMs", core.frameMs())
                .put("frameMaxMs", core.frameMaxMs())
                .put("frameP95Ms", core.frameP95Ms())
                .put("medianMs", core.medianMs())
                .put("worstFrameMs", core.worstFrameMs())
                .put("worstSection", Json.obj()
                        .put("name", core.sectionName(worst))
                        .put("ms", core.worstSectionMs(worst)))
                .put("hitchCount33", core.hitchCount33())
                .put("cpu", cpu);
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
