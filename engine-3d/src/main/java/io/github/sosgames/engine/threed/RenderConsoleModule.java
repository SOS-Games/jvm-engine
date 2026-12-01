package io.github.sosgames.engine.threed;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;

import java.util.List;

public final class RenderConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-3d";
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new PassesCommand());
    }

    static Json.Obj describe(RenderPipeline pipeline) {
        if (pipeline == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("count", 0)
                    .put("passes", Json.arr());
        }
        return pipeline.toJson();
    }

    private static final class PassesCommand implements Command {
        @Override
        public String name() {
            return "render.passes";
        }

        @Override
        public String description() {
            return "Active render passes in pipeline order";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describe(RenderProbe.pipeline()));
        }
    }
}
