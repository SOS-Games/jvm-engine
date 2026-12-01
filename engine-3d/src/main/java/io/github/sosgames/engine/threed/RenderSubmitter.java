package io.github.sosgames.engine.threed;

/**
 * Sink for one frame of drawables. A scene-graph walker or an ECS system can fill it.
 * {@code sortKey} is the game's coarse bucket. {@code depth} is view-space distance.
 */
public interface RenderSubmitter {
    int submit(int meshId, int materialId, int shaderId, int sortKey, float depth);
}
