package io.github.sosgames.engine.core;

/**
 * A window rect as fractions of the stage or view: x and y are
 * the top-left corner offsets, w and h the size. y grows
 * downward from the top edge, matching the tracked-window
 * fraction convention games keep in settings. Plain data:
 * no units, no game types. Convert at the game boundary.
 */
public record WindowRect(float x, float y, float w, float h) {
}
