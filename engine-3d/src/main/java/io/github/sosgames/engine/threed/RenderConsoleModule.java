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
        registry.register(new LightsCommand());
        registry.register(new ShadowsCommand());
    }

    static Json.Obj describeLights(LightSelector selector, int cellLights) {
        if (selector == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("lights", 0)
                    .put("avgPicked", 0.0)
                    .put("maxPicked", 0)
                    .put("uploadsSkipped", 0L);
        }
        return Json.obj()
                .put("bound", true)
                .put("lights", cellLights)
                .put("avgPicked", selector.averagePicked())
                .put("maxPicked", selector.maxPicked())
                .put("uploadsSkipped", selector.uploadsSkipped());
    }

    static Json.Obj describeShadows(DirectionalShadowMap shadow, boolean enabled, int casters, int tris) {
        if (shadow == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("enabled", false)
                    .put("size", 0)
                    .put("box", 0.0)
                    .put("casters", 0)
                    .put("tris", 0);
        }
        return Json.obj()
                .put("bound", true)
                .put("enabled", enabled)
                .put("size", shadow.size())
                .put("box", (double) shadow.halfSize())
                .put("casters", casters)
                .put("tris", tris);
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

    private static final class LightsCommand implements Command {
        @Override
        public String name() {
            return "lights.stats";
        }

        @Override
        public String description() {
            return "Cell light count and per-mesh pick averages";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describeLights(LightProbe.selector(), LightProbe.cellLights()));
        }
    }

    private static final class ShadowsCommand implements Command {
        @Override
        public String name() {
            return "shadows.stats";
        }

        @Override
        public String description() {
            return "Shadow feature state and last pass caster counts";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describeShadows(ShadowProbe.shadow(), ShadowProbe.lastEnabled(),
                ShadowProbe.lastCasters(), ShadowProbe.lastTris()));
        }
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
