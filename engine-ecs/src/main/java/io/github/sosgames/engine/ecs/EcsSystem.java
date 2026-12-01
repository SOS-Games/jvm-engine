package io.github.sosgames.engine.ecs;

@FunctionalInterface
public interface EcsSystem {
    void update(EcsWorld world, float deltaSeconds);
}
