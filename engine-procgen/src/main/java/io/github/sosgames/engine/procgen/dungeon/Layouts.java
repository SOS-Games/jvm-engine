package io.github.sosgames.engine.procgen.dungeon;

import io.github.sosgames.engine.procgen.dungeon.accretion.AccretionGenerator;
import io.github.sosgames.engine.procgen.dungeon.corridor.CorridorNetworkGenerator;
import io.github.sosgames.engine.procgen.dungeon.template.TemplateStitchConfig;
import io.github.sosgames.engine.procgen.dungeon.template.TemplateStitchGenerator;

public final class Layouts {
    public static final String DEFAULT = "accretion";

    private Layouts() {
    }

    public static LayoutGenerator of(String style) {
        if (style == null) {
            throw new IllegalArgumentException("style");
        }
        return switch (style) {
            case "corridor" -> new CorridorNetworkGenerator();
            case "accretion" -> new AccretionGenerator();
            case "template" -> throw new IllegalArgumentException(
                    "style template needs a TemplateStitchConfig: use Layouts.of(style, config)");
            default -> throw new IllegalArgumentException("style " + style);
        };
    }

    /** The template style needs a caller-supplied template library, so it takes its config here. */
    public static LayoutGenerator of(String style, TemplateStitchConfig stitchConfig) {
        if (style == null) {
            throw new IllegalArgumentException("style");
        }
        return switch (style) {
            case "corridor" -> new CorridorNetworkGenerator();
            case "accretion" -> new AccretionGenerator();
            case "template" -> new TemplateStitchGenerator(stitchConfig);
            default -> throw new IllegalArgumentException("style " + style);
        };
    }
}
