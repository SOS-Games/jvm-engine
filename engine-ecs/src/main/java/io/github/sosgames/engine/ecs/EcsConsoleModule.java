package io.github.sosgames.engine.ecs;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;

import java.util.List;

public final class EcsConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-ecs";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new StatsCommand());
    }

    private static final class StatsCommand implements Command {
        @Override
        public String name() {
            return "ecs.stats";
        }

        @Override
        public String description() {
            return "Entity, component, and system counts";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(EcsStats.toJson(EcsProbe.world()));
        }
    }
}
