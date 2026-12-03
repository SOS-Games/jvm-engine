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
        registry.register(new SystemsCommand());
        registry.register(new EntitiesCommand());
    }

    private static final class StatsCommand implements Command {
        @Override
        public String name() {
            return "ecs.stats";
        }

        @Override
        public String description() {
            return "Entity, component, system, and family counts";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(EcsStats.stats(EcsProbe.engine()));
        }
    }

    private static final class SystemsCommand implements Command {
        @Override
        public String name() {
            return "ecs.systems";
        }

        @Override
        public String description() {
            return "Systems in update order, with priority and enabled state";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(EcsStats.systems(EcsProbe.engine()));
        }
    }

    private static final class EntitiesCommand implements Command {
        @Override
        public String name() {
            return "ecs.entities";
        }

        @Override
        public String description() {
            return "Entities in index order, with generation and component types";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(EcsStats.entities(EcsProbe.engine()));
        }
    }
}
