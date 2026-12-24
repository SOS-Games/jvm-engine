package io.github.sosgames.engine.procgen.dungeon.template;

import io.github.sosgames.engine.procgen.dungeon.common.Facing;
import io.github.sosgames.engine.procgen.dungeon.common.Tile;
import io.github.sosgames.engine.procgen.dungeon.common.TileGrid;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A validated set of room templates. Templates are sorted by id, so role lookups and weighted
 * picks are deterministic. Load from JSON strings, a directory of {@code .json} files, or
 * classpath resources.
 */
public final class TemplateLibrary {
    private final List<RoomTemplate> templates;
    private final Map<String, RoomTemplate> byId;

    private TemplateLibrary(List<RoomTemplate> loaded) {
        List<RoomTemplate> sorted = new ArrayList<>(loaded);
        sorted.sort(Comparator.comparing(template -> template.id));
        Map<String, RoomTemplate> index = new HashMap<>();
        for (RoomTemplate template : sorted) {
            if (index.putIfAbsent(template.id, template) != null) {
                throw new IllegalArgumentException("duplicate template id '" + template.id + "'");
            }
        }
        this.templates = List.copyOf(sorted);
        this.byId = Map.copyOf(index);
    }

    public static TemplateLibrary load(String... jsonTexts) {
        return load(List.of(jsonTexts));
    }

    public static TemplateLibrary load(List<String> jsonTexts) {
        List<RoomTemplate> loaded = new ArrayList<>(jsonTexts.size());
        for (String text : jsonTexts) {
            loaded.add(parseTemplate(text));
        }
        return new TemplateLibrary(loaded);
    }

    public static TemplateLibrary loadDirectory(Path directory) throws IOException {
        List<Path> files = new ArrayList<>();
        try (var stream = Files.list(directory)) {
            stream.filter(path -> path.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .forEach(files::add);
        }
        List<String> texts = new ArrayList<>(files.size());
        for (Path file : files) {
            texts.add(Files.readString(file, StandardCharsets.UTF_8));
        }
        return load(texts);
    }

    public static TemplateLibrary loadClasspath(String... resourcePaths) {
        List<String> texts = new ArrayList<>(resourcePaths.length);
        for (String path : resourcePaths) {
            try (InputStream in = TemplateLibrary.class.getClassLoader().getResourceAsStream(path)) {
                if (in == null) {
                    throw new IllegalArgumentException("classpath resource not found: " + path);
                }
                texts.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new UncheckedIOException("reading classpath resource " + path, ex);
            }
        }
        return load(texts);
    }

    /** All templates, sorted by id. */
    public List<RoomTemplate> templates() {
        return templates;
    }

    /** Templates carrying the role, sorted by id. Empty when none match. */
    public List<RoomTemplate> byRole(String role) {
        List<RoomTemplate> out = new ArrayList<>();
        for (RoomTemplate template : templates) {
            if (template.hasRole(role)) {
                out.add(template);
            }
        }
        return List.copyOf(out);
    }

    public Optional<RoomTemplate> get(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public static RoomTemplate parseTemplate(String json) {
        Object root = MiniJson.parse(json);
        Map<String, Object> obj = asObject(root, "template");
        String id = optString(obj, "id", "");
        try {
            return buildTemplate(obj, id);
        } catch (IllegalArgumentException ex) {
            if (id.isBlank() || ex.getMessage() != null && ex.getMessage().startsWith("template '")) {
                throw ex;
            }
            throw new IllegalArgumentException("template '" + id + "': " + ex.getMessage(), ex);
        }
    }

    private static RoomTemplate buildTemplate(Map<String, Object> obj, String id) {
        int width = reqInt(obj, "width");
        int height = reqInt(obj, "height");
        List<String> roles = reqStringList(obj, "roles");
        double weight = optDouble(obj, "weight", 1.0);
        boolean allowRotate = optBool(obj, "allowRotate", false);
        boolean allowMirror = optBool(obj, "allowMirror", false);

        Map<Character, RoomTemplate.CellLegend> legend = new TreeMap<>();
        Map<String, Object> legendObj = reqObject(obj, "legend");
        for (Map.Entry<String, Object> entry : legendObj.entrySet()) {
            if (entry.getKey().length() != 1) {
                throw new IllegalArgumentException("legend key '" + entry.getKey() + "' must be one character");
            }
            Map<String, Object> cell = asObject(entry.getValue(), "legend '" + entry.getKey() + "'");
            Tile floor = tile(reqString(cell, "floor"));
            Byte obstacle = optLayerByte(cell, "obstacle");
            Byte ceiling = optLayerByte(cell, "ceiling");
            int flags = 0;
            if (cell.containsKey("flags")) {
                for (String name : stringList(cell.get("flags"), "flags")) {
                    flags |= flagMask(name);
                }
            }
            legend.put(entry.getKey().charAt(0), new RoomTemplate.CellLegend(floor, obstacle, ceiling, flags));
        }

        List<String> rows = reqStringList(obj, "rows");
        List<String> obstacleRows = optStringList(obj, "obstacleRows");
        List<String> ceilingRows = optStringList(obj, "ceilingRows");
        List<String> flagRows = optStringList(obj, "flagRows");

        List<TemplateConnector> connectors = new ArrayList<>();
        for (Object item : optArray(obj, "connectors")) {
            Map<String, Object> c = asObject(item, "connector");
            connectors.add(new TemplateConnector(
                    optString(c, "id", ""),
                    edge(reqString(c, "edge")),
                    reqInt(c, "offset"),
                    optInt(c, "width", 1),
                    optString(c, "group", ""),
                    optBool(c, "required", false)));
        }

        List<SubroomSlot> slots = new ArrayList<>();
        for (Object item : optArray(obj, "subroomSlots")) {
            Map<String, Object> s = asObject(item, "subroomSlot");
            slots.add(new SubroomSlot(
                    optString(s, "id", ""),
                    reqInt(s, "x"),
                    reqInt(s, "y"),
                    reqInt(s, "width"),
                    reqInt(s, "height"),
                    reqString(s, "role"),
                    optBool(s, "optional", false),
                    optBool(s, "allowRotate", false),
                    optBool(s, "allowMirror", false)));
        }

        Map<String, String> metadata = new TreeMap<>();
        if (obj.containsKey("metadata")) {
            for (Map.Entry<String, Object> entry : asObject(obj.get("metadata"), "metadata").entrySet()) {
                if (!(entry.getValue() instanceof String value)) {
                    throw new IllegalArgumentException("metadata '" + entry.getKey() + "' must be a string");
                }
                metadata.put(entry.getKey(), value);
            }
        }

        return new RoomTemplate(id, width, height, roles, weight, allowRotate, allowMirror, legend,
                rows, obstacleRows, ceilingRows, flagRows, connectors, slots, metadata);
    }

    private static Tile tile(String name) {
        try {
            return Tile.valueOf(name);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalArgumentException("unknown tile '" + name + "'");
        }
    }

    private static Byte optLayerByte(Map<String, Object> obj, String key) {
        if (!obj.containsKey(key)) {
            return null;
        }
        String name = reqString(obj, key);
        if ("EMPTY".equals(name)) {
            return TileGrid.EMPTY_LAYER;
        }
        return tile(name).code;
    }

    private static int flagMask(String name) {
        String normalized = name.startsWith("FLAG_") ? name.substring("FLAG_".length()) : name;
        return switch (normalized) {
            case "NO_SPAWN" -> TileGrid.FLAG_NO_SPAWN;
            case "NO_HAZARD" -> TileGrid.FLAG_NO_HAZARD;
            case "NO_PICKUP" -> TileGrid.FLAG_NO_PICKUP;
            case "NO_DIG" -> TileGrid.FLAG_NO_DIG;
            case "OPEN_CEILING" -> TileGrid.FLAG_OPEN_CEILING;
            case "PROTECTED" -> TileGrid.FLAG_PROTECTED;
            default -> throw new IllegalArgumentException("unknown flag '" + name + "'");
        };
    }

    private static Facing edge(String name) {
        return switch (name) {
            case "NORTH", "N" -> Facing.N;
            case "SOUTH", "S" -> Facing.S;
            case "EAST", "E" -> Facing.E;
            case "WEST", "W" -> Facing.W;
            default -> throw new IllegalArgumentException("unknown edge '" + name + "'");
        };
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(Object value, String what) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException(what + " must be a JSON object");
        }
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> reqObject(Map<String, Object> obj, String key) {
        if (!obj.containsKey(key)) {
            throw new IllegalArgumentException("missing \"" + key + "\"");
        }
        return asObject(obj.get(key), "\"" + key + "\"");
    }

    @SuppressWarnings("unchecked")
    private static List<Object> optArray(Map<String, Object> obj, String key) {
        if (!obj.containsKey(key)) {
            return List.of();
        }
        Object value = obj.get(key);
        if (!(value instanceof List)) {
            throw new IllegalArgumentException("\"" + key + "\" must be a JSON array");
        }
        return (List<Object>) value;
    }

    private static List<String> stringList(Object value, String what) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException(what + " must be a JSON array of strings");
        }
        List<String> out = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof String text)) {
                throw new IllegalArgumentException(what + " must be a JSON array of strings");
            }
            out.add(text);
        }
        return out;
    }

    private static List<String> reqStringList(Map<String, Object> obj, String key) {
        if (!obj.containsKey(key)) {
            throw new IllegalArgumentException("missing \"" + key + "\"");
        }
        return stringList(obj.get(key), "\"" + key + "\"");
    }

    private static List<String> optStringList(Map<String, Object> obj, String key) {
        return obj.containsKey(key) ? stringList(obj.get(key), "\"" + key + "\"") : List.of();
    }

    private static String reqString(Map<String, Object> obj, String key) {
        Object value = obj.get(key);
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("missing or non-string \"" + key + "\"");
        }
        return text;
    }

    private static String optString(Map<String, Object> obj, String key, String fallback) {
        if (!obj.containsKey(key)) {
            return fallback;
        }
        return reqString(obj, key);
    }

    private static boolean optBool(Map<String, Object> obj, String key, boolean fallback) {
        if (!obj.containsKey(key)) {
            return fallback;
        }
        Object value = obj.get(key);
        if (!(value instanceof Boolean bool)) {
            throw new IllegalArgumentException("\"" + key + "\" must be a boolean");
        }
        return bool;
    }

    private static double optDouble(Map<String, Object> obj, String key, double fallback) {
        if (!obj.containsKey(key)) {
            return fallback;
        }
        Object value = obj.get(key);
        if (!(value instanceof Double number)) {
            throw new IllegalArgumentException("\"" + key + "\" must be a number");
        }
        return number;
    }

    private static int reqInt(Map<String, Object> obj, String key) {
        return (int) reqIntegral(obj, key);
    }

    private static int optInt(Map<String, Object> obj, String key, int fallback) {
        if (!obj.containsKey(key)) {
            return fallback;
        }
        long value = reqIntegral(obj, key);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("\"" + key + "\" is out of int range");
        }
        return (int) value;
    }

    private static long reqIntegral(Map<String, Object> obj, String key) {
        Object value = obj.get(key);
        if (!(value instanceof Double number) || number != Math.rint(number)
                || Double.isInfinite(number)) {
            throw new IllegalArgumentException("missing or non-integer \"" + key + "\"");
        }
        return number.longValue();
    }
}
