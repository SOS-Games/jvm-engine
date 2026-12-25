package io.github.sosgames.engine.procgen.dungeon.common;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Optional constraints for start/exit placement in {@link EntranceExitPlacer}. The defaults
 * reproduce the original stair placement exactly: a 3×3 open block around the stair cell, no
 * tag exclusions, exit in the room furthest along the room graph, same-room fallback allowed.
 */
public final class PlacementRules {
    /** Open floor required on every side of the stair cell. 1 gives the classic 3×3 block. */
    public final int clearanceRadius;
    /** Rooms carrying any of these tags are never chosen for the start. */
    public final Set<String> excludedStartTags;
    /** Rooms carrying any of these tags are never chosen for the exit. */
    public final Set<String> excludedExitTags;
    /** Prefer an exit room in the grid quadrant opposite the start room. Falls back to furthest hops. */
    public final boolean requireOppositeQuadrant;
    /** Minimum room-graph hops for the exit room. Falls back to any candidate when none qualify. */
    public final int minGraphHops;
    /** Stair cells must stay this many tiles inside the outer grid edge. 0 disables the check. */
    public final int borderBuffer;
    /** When no second room qualifies, place the exit in the start room instead of returning -1. */
    public final boolean allowSameRoomFallback;
    /** When non-null, the exit pool is first restricted to rooms carrying this tag, if any qualify. */
    public final String preferredExitTag;

    public PlacementRules(int clearanceRadius, Set<String> excludedStartTags, Set<String> excludedExitTags,
            boolean requireOppositeQuadrant, int minGraphHops, int borderBuffer,
            boolean allowSameRoomFallback, String preferredExitTag) {
        if (clearanceRadius < 0) {
            throw new IllegalArgumentException("clearanceRadius");
        }
        if (minGraphHops < 0) {
            throw new IllegalArgumentException("minGraphHops");
        }
        if (borderBuffer < 0) {
            throw new IllegalArgumentException("borderBuffer");
        }
        this.clearanceRadius = clearanceRadius;
        this.excludedStartTags = copy(excludedStartTags);
        this.excludedExitTags = copy(excludedExitTags);
        this.requireOppositeQuadrant = requireOppositeQuadrant;
        this.minGraphHops = minGraphHops;
        this.borderBuffer = borderBuffer;
        this.allowSameRoomFallback = allowSameRoomFallback;
        this.preferredExitTag = preferredExitTag;
    }

    public static PlacementRules defaults() {
        return new PlacementRules(1, Set.of(), Set.of(), false, 0, 0, true, null);
    }

    public static Builder builder() {
        return new Builder();
    }

    private static Set<String> copy(Set<String> tags) {
        return tags == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(tags));
    }

    public static final class Builder {
        private int clearanceRadius = 1;
        private Set<String> excludedStartTags = Set.of();
        private Set<String> excludedExitTags = Set.of();
        private boolean requireOppositeQuadrant;
        private int minGraphHops;
        private int borderBuffer;
        private boolean allowSameRoomFallback = true;
        private String preferredExitTag;

        public Builder clearanceRadius(int value) {
            this.clearanceRadius = value;
            return this;
        }

        public Builder excludedStartTags(Set<String> value) {
            this.excludedStartTags = value;
            return this;
        }

        public Builder excludedExitTags(Set<String> value) {
            this.excludedExitTags = value;
            return this;
        }

        public Builder requireOppositeQuadrant(boolean value) {
            this.requireOppositeQuadrant = value;
            return this;
        }

        public Builder minGraphHops(int value) {
            this.minGraphHops = value;
            return this;
        }

        public Builder borderBuffer(int value) {
            this.borderBuffer = value;
            return this;
        }

        public Builder allowSameRoomFallback(boolean value) {
            this.allowSameRoomFallback = value;
            return this;
        }

        public Builder preferredExitTag(String value) {
            this.preferredExitTag = value;
            return this;
        }

        public PlacementRules build() {
            return new PlacementRules(clearanceRadius, excludedStartTags, excludedExitTags,
                    requireOppositeQuadrant, minGraphHops, borderBuffer, allowSameRoomFallback,
                    preferredExitTag);
        }
    }
}
