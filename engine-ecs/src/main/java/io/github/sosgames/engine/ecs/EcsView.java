package io.github.sosgames.engine.ecs;

/**
 * Counts a console or a future Ashley wrapper can report.
 * This module does not depend on Ashley; wrap the fork by implementing this view.
 */
public interface EcsView {
    int entityCount();

    int componentCount();

    int systemCount();
}
