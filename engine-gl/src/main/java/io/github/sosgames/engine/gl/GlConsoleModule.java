package io.github.sosgames.engine.gl;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;

import java.util.List;

public final class GlConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-gl";
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new TimersCommand());
        registry.register(new TexturesCommand());
    }

    static Json.Obj describe(TextureCache cache) {
        if (cache == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("count", 0)
                    .put("bytes", 0L)
                    .put("hits", 0L)
                    .put("misses", 0L);
        }
        return Json.obj()
                .put("bound", true)
                .put("count", cache.count())
                .put("bytes", cache.bytes())
                .put("hits", cache.hits())
                .put("misses", cache.misses());
    }

    static Json.Obj describe(GpuTimerRing ring) {
        if (ring == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("capacity", 0)
                    .put("occupied", 0)
                    .put("ready", 0)
                    .put("dropped", 0)
                    .put("samples", Json.arr());
        }
        Json.Arr samples = Json.arr();
        int ready = ring.readyCount();
        for (int i = 0; i < ready; i++) {
            samples.add(Json.obj()
                    .put("label", ring.readyLabel(i))
                    .put("nanos", ring.readyNanos(i)));
        }
        return Json.obj()
                .put("bound", true)
                .put("capacity", ring.capacity())
                .put("occupied", ring.occupied())
                .put("ready", ready)
                .put("dropped", ring.dropped())
                .put("samples", samples);
    }

    private static final class TexturesCommand implements Command {
        @Override
        public String name() {
            return "gl.textures";
        }

        @Override
        public String description() {
            return "Texture cache count, uploaded bytes, and decode hits and misses";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describe(TextureProbe.cache()));
        }
    }

    private static final class TimersCommand implements Command {
        @Override
        public String name() {
            return "gl.timers";
        }

        @Override
        public String description() {
            return "GPU timer ring occupancy and the ready prefix";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describe(GlProbe.ring()));
        }
    }
}
