package io.github.sosgames.engine.procgen;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;
import io.github.sosgames.engine.procgen.dungeon.LayoutConfig;
import io.github.sosgames.engine.procgen.dungeon.Layouts;
import io.github.sosgames.engine.procgen.dungeon.common.AsciiMap;
import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;
import io.github.sosgames.engine.procgen.dungeon.common.Placement;
import io.github.sosgames.engine.procgen.dungeon.common.PlacementType;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Headless dungeon generation commands. Generation is seeded, so the same
 * style, seed, and config always give the same dungeon.
 */
public final class ProcgenConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-procgen";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new StylesCommand());
        registry.register(new DungeonCommand());
        registry.register(new StatsCommand());
    }

    private static final class StylesCommand implements Command {
        @Override
        public String name() {
            return "procgen.styles";
        }

        @Override
        public String description() {
            return "List dungeon layout styles and the default";
        }

        @Override
        public CommandResult execute(List<String> args) {
            Json.Arr styles = Json.arr();
            styles.add("corridor");
            styles.add("accretion");
            return CommandResult.ok(Json.obj()
                    .put("styles", styles)
                    .put("default", Layouts.DEFAULT));
        }
    }

    private static final class DungeonCommand implements Command {
        @Override
        public String name() {
            return "procgen.dungeon";
        }

        @Override
        public String description() {
            return "Generate one dungeon as ASCII. Args: --style corridor|accretion --seed N "
                    + "[--width N --height N --rooms N --buffer N --loop-ratio X]";
        }

        @Override
        public CommandResult execute(List<String> args) {
            Args parsed = Args.parse(args);
            parsed.requireOnly(CONFIG_KEYS);
            String style = styleOf(parsed);
            long seed = seedOf(parsed);
            LayoutConfig config = configOf(style, parsed);
            Dungeon dungeon = Layouts.of(style).generate(config, seed);
            return CommandResult.ok(Json.obj()
                    .put("style", style)
                    .put("seed", seed)
                    .put("width", dungeon.config.width)
                    .put("height", dungeon.config.height)
                    .put("rooms", dungeon.rooms.size())
                    .put("corridors", dungeon.corridors.size())
                    .put("placements", dungeon.placements.size())
                    .put("placementsByType", placementCounts(dungeon))
                    .put("map", AsciiMap.render(dungeon)));
        }
    }

    private static final class StatsCommand implements Command {
        @Override
        public String name() {
            return "procgen.stats";
        }

        @Override
        public String description() {
            return "Generate a style over a seed range. Args: --style corridor|accretion "
                    + "--from A --to B (inclusive, max 1000 seeds), plus dungeon config overrides";
        }

        @Override
        public CommandResult execute(List<String> args) {
            Args parsed = Args.parse(args);
            parsed.requireOnly(STATS_KEYS);
            String style = styleOf(parsed);
            long from = longOf(parsed, "from", longOf(parsed, "seed-from", longOf(parsed, "start", 1L)));
            Long count = longObjOf(parsed, "count");
            long to = longOf(parsed, "to", longOf(parsed, "seed-to",
                    longOf(parsed, "end", count == null ? from + 4 : from + count - 1)));
            if (to < from) {
                throw new IllegalArgumentException("--to must not be before --from");
            }
            if (to - from + 1 > 1000) {
                throw new IllegalArgumentException("seed range too large (max 1000 seeds)");
            }
            LayoutConfig config = configOf(style, parsed);
            Json.Arr seeds = Json.arr();
            long totalMillis = 0;
            for (long seed = from; seed <= to; seed++) {
                long started = System.nanoTime();
                Dungeon dungeon = Layouts.of(style).generate(config, seed);
                long millis = (System.nanoTime() - started) / 1_000_000L;
                totalMillis += millis;
                seeds.add(Json.obj()
                        .put("seed", seed)
                        .put("rooms", dungeon.rooms.size())
                        .put("corridors", dungeon.corridors.size())
                        .put("placements", dungeon.placements.size())
                        .put("millis", millis));
            }
            int generated = seeds.size();
            return CommandResult.ok(Json.obj()
                    .put("style", style)
                    .put("from", from)
                    .put("to", to)
                    .put("count", generated)
                    .put("totalMillis", totalMillis)
                    .put("avgMillis", totalMillis / (double) generated)
                    .put("seeds", seeds));
        }
    }

    private static final Set<String> CONFIG_KEYS = Set.of(
            "style", "seed", "width", "height", "rooms",
            "min-room-width", "max-room-width", "min-room-height", "max-room-height",
            "buffer", "room-buffer", "loop-ratio");

    private static final Set<String> STATS_KEYS = Set.of(
            "style", "from", "to", "count", "seed-from", "seed-to", "start", "end",
            "width", "height", "rooms",
            "min-room-width", "max-room-width", "min-room-height", "max-room-height",
            "buffer", "room-buffer", "loop-ratio");

    private static String styleOf(Args args) {
        String style = args.flags.get("style");
        if (style == null && !args.positional.isEmpty()) {
            style = args.positional.get(0);
        }
        if (style == null || style.isBlank()) {
            style = Layouts.DEFAULT;
        }
        if (!"corridor".equals(style) && !"accretion".equals(style)) {
            throw new IllegalArgumentException(
                    "unknown style: " + style + " (expected corridor or accretion)");
        }
        return style;
    }

    private static long seedOf(Args args) {
        Long seed = longObjOf(args, "seed");
        if (seed != null) {
            return seed;
        }
        if (args.positional.size() > 1) {
            return parseLong(args.positional.get(1), "seed");
        }
        return 1L;
    }

    private static LayoutConfig configOf(String style, Args args) {
        LayoutConfig base = "accretion".equals(style) ? LayoutConfig.attached() : LayoutConfig.standard();
        Integer width = intObjOf(args, "width");
        Integer height = intObjOf(args, "height");
        Integer rooms = intObjOf(args, "rooms");
        Integer minWidth = intObjOf(args, "min-room-width");
        Integer maxWidth = intObjOf(args, "max-room-width");
        Integer minHeight = intObjOf(args, "min-room-height");
        Integer maxHeight = intObjOf(args, "max-room-height");
        Integer buffer = intObjOf(args, "buffer");
        if (buffer == null) {
            buffer = intObjOf(args, "room-buffer");
        }
        Double loopRatio = doubleObjOf(args, "loop-ratio");
        if (width == null && height == null && rooms == null && minWidth == null && maxWidth == null
                && minHeight == null && maxHeight == null && buffer == null && loopRatio == null) {
            return base;
        }
        return new LayoutConfig(
                width == null ? base.width : width,
                height == null ? base.height : height,
                rooms == null ? base.roomCount : rooms,
                minWidth == null ? base.minRoomWidth : minWidth,
                maxWidth == null ? base.maxRoomWidth : maxWidth,
                minHeight == null ? base.minRoomHeight : minHeight,
                maxHeight == null ? base.maxRoomHeight : maxHeight,
                buffer == null ? base.roomBuffer : buffer,
                loopRatio == null ? base.loopRatio : loopRatio,
                base.minLoopDistance, base.deadEndKeep, base.secretRoomChance,
                base.caves, base.vaultCount, base.floorRatio, base.placers,
                base.rockBorder, base.openRegionCount, base.openRegionMinSize, base.openRegionMaxSize,
                base.wallSharing, base.roomGapMin, base.roomGapMax, base.loopMaxDistance, base.loopCount,
                base.pillarChance, base.alcoveChance, base.partitionChance, base.hazardChance);
    }

    private static Json.Obj placementCounts(Dungeon dungeon) {
        Map<PlacementType, Integer> counts = new EnumMap<>(PlacementType.class);
        for (Placement placement : dungeon.placements) {
            counts.merge(placement.type, 1, Integer::sum);
        }
        Json.Obj byType = Json.obj();
        for (PlacementType type : PlacementType.values()) {
            Integer count = counts.get(type);
            if (count != null) {
                byType.put(type.name(), count);
            }
        }
        return byType;
    }

    private static long longOf(Args args, String key, long fallback) {
        Long value = longObjOf(args, key);
        return value == null ? fallback : value;
    }

    private static Long longObjOf(Args args, String key) {
        String value = args.flags.get(key);
        return value == null ? null : parseLong(value, key);
    }

    private static Integer intObjOf(Args args, String key) {
        String value = args.flags.get(key);
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid --" + key + ": " + value);
        }
    }

    private static Double doubleObjOf(Args args, String key) {
        String value = args.flags.get(key);
        if (value == null) {
            return null;
        }
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid --" + key + ": " + value);
        }
    }

    private static long parseLong(String value, String key) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid --" + key + ": " + value);
        }
    }

    /** Flag tokens: --key value, --key=value, key=value, plus bare positionals. */
    private static final class Args {
        private final Map<String, String> flags = new LinkedHashMap<>();
        private final java.util.List<String> positional = new java.util.ArrayList<>();

        static Args parse(List<String> tokens) {
            Args args = new Args();
            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if (token.startsWith("--") && token.length() > 2) {
                    String body = token.substring(2);
                    int eq = body.indexOf('=');
                    if (eq >= 0) {
                        args.flags.put(body.substring(0, eq), body.substring(eq + 1));
                    } else {
                        if (i + 1 >= tokens.size()) {
                            throw new IllegalArgumentException("missing value for --" + body);
                        }
                        args.flags.put(body, tokens.get(++i));
                    }
                } else if (isKeyValue(token)) {
                    int eq = token.indexOf('=');
                    args.flags.put(token.substring(0, eq), token.substring(eq + 1));
                } else {
                    args.positional.add(token);
                }
            }
            return args;
        }

        private static boolean isKeyValue(String token) {
            int eq = token.indexOf('=');
            if (eq <= 0) {
                return false;
            }
            for (int i = 0; i < eq; i++) {
                char c = token.charAt(i);
                if (!Character.isLetter(c) && c != '-' && c != '_') {
                    return false;
                }
            }
            return true;
        }

        void requireOnly(Set<String> allowed) {
            for (String key : flags.keySet()) {
                if (!allowed.contains(key)) {
                    throw new IllegalArgumentException("unknown argument: --" + key);
                }
            }
        }
    }
}
