package io.github.sosgames.engine.physics;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;

import java.util.List;

/** {@code physics.stats}, {@code physics.bodies}, and {@code physics.raycast}. */
public final class PhysicsConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-physics";
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new StatsCommand());
        registry.register(new BodiesCommand());
        registry.register(new RaycastCommand());
    }

    private static final class StatsCommand implements Command {
        @Override
        public String name() {
            return "physics.stats";
        }

        @Override
        public String description() {
            return "Bodies, shapes, cache hits, and the last step";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(PhysicsStats.stats(PhysicsProbe.world()));
        }
    }

    private static final class BodiesCommand implements Command {
        @Override
        public String name() {
            return "physics.bodies";
        }

        @Override
        public String description() {
            return "Bodies: type, mass, velocity, capsule size, position";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(PhysicsStats.bodies(PhysicsProbe.world()));
        }
    }

    private static final class RaycastCommand implements Command {
        @Override
        public String name() {
            return "physics.raycast";
        }

        @Override
        public String description() {
            return "Ray from x y z to x y z, with an optional group and mask";
        }

        @Override
        public CommandResult execute(List<String> args) {
            PhysicsWorld world = PhysicsProbe.world();
            if (world == null) {
                return CommandResult.ok(PhysicsStats.raycast(null, 0f, 0f, 0f, 0f, 0f, 0f));
            }
            if (args.size() != 6 && args.size() != 8) {
                return CommandResult.fail("usage: physics.raycast x y z x y z [group mask]");
            }
            float[] n = new float[6];
            for (int i = 0; i < 6; i++) {
                try {
                    n[i] = Float.parseFloat(args.get(i));
                } catch (NumberFormatException ex) {
                    return CommandResult.fail("usage: physics.raycast x y z x y z [group mask]");
                }
            }
            int group = world.rayGroup();
            int mask = world.rayMask();
            if (args.size() == 8) {
                try {
                    group = Integer.parseInt(args.get(6));
                    mask = Integer.parseInt(args.get(7));
                } catch (NumberFormatException ex) {
                    return CommandResult.fail("usage: physics.raycast x y z x y z [group mask]");
                }
            }
            return CommandResult.ok(PhysicsStats.raycast(world, n[0], n[1], n[2], n[3], n[4], n[5], group, mask));
        }
    }
}
