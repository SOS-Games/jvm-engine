package io.github.sosgames.engine.procgen.dungeon.template;

import io.github.sosgames.engine.procgen.dungeon.common.PlacementRules;

import java.util.List;

/**
 * Knobs for {@link TemplateStitchGenerator}. The template library is caller-provided; the engine
 * ships no game-authored templates. A {@code maxRooms} of 0 falls back to
 * {@code LayoutConfig.roomCount}; a {@code borderMargin} of 0 falls back to
 * {@code LayoutConfig.rockBorder}.
 */
public final class TemplateStitchConfig {
    public final TemplateLibrary library;
    public final String startRole;
    public final List<String> fillRoles;
    public final String exitRole;
    public final int minRooms;
    public final int maxRooms;
    public final int maxSubroomDepth;
    public final int maxAttemptsPerFrontier;
    public final boolean sealUnusedConnectors;
    public final boolean connectDisjointFallback;
    public final PlacementRules placementRules;
    public final int borderMargin;

    public TemplateStitchConfig(TemplateLibrary library) {
        this(new Builder(library));
    }

    private TemplateStitchConfig(Builder builder) {
        this.library = builder.library;
        this.startRole = builder.startRole;
        this.fillRoles = List.copyOf(builder.fillRoles);
        this.exitRole = builder.exitRole;
        this.minRooms = builder.minRooms;
        this.maxRooms = builder.maxRooms;
        this.maxSubroomDepth = builder.maxSubroomDepth;
        this.maxAttemptsPerFrontier = builder.maxAttemptsPerFrontier;
        this.sealUnusedConnectors = builder.sealUnusedConnectors;
        this.connectDisjointFallback = builder.connectDisjointFallback;
        this.placementRules = builder.placementRules;
        this.borderMargin = builder.borderMargin;
    }

    public static Builder builder(TemplateLibrary library) {
        return new Builder(library);
    }

    public static final class Builder {
        private final TemplateLibrary library;
        private String startRole = "start";
        private List<String> fillRoles = List.of("normal");
        private String exitRole;
        private int minRooms = 1;
        private int maxRooms;
        private int maxSubroomDepth = 3;
        private int maxAttemptsPerFrontier = 64;
        private boolean sealUnusedConnectors = true;
        private boolean connectDisjointFallback;
        private PlacementRules placementRules = PlacementRules.defaults();
        private int borderMargin;

        public Builder(TemplateLibrary library) {
            this.library = library;
        }

        public Builder startRole(String value) {
            this.startRole = value;
            return this;
        }

        public Builder fillRoles(List<String> value) {
            this.fillRoles = value;
            return this;
        }

        public Builder fillRoles(String... value) {
            this.fillRoles = List.of(value);
            return this;
        }

        public Builder exitRole(String value) {
            this.exitRole = value;
            return this;
        }

        public Builder minRooms(int value) {
            this.minRooms = value;
            return this;
        }

        public Builder maxRooms(int value) {
            this.maxRooms = value;
            return this;
        }

        public Builder maxSubroomDepth(int value) {
            this.maxSubroomDepth = value;
            return this;
        }

        public Builder maxAttemptsPerFrontier(int value) {
            this.maxAttemptsPerFrontier = value;
            return this;
        }

        public Builder sealUnusedConnectors(boolean value) {
            this.sealUnusedConnectors = value;
            return this;
        }

        public Builder connectDisjointFallback(boolean value) {
            this.connectDisjointFallback = value;
            return this;
        }

        public Builder placementRules(PlacementRules value) {
            this.placementRules = value;
            return this;
        }

        public Builder borderMargin(int value) {
            this.borderMargin = value;
            return this;
        }

        public TemplateStitchConfig build() {
            return new TemplateStitchConfig(this);
        }
    }
}
