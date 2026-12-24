package io.github.sosgames.engine.procgen.dungeon.template;

import io.github.sosgames.engine.procgen.dungeon.common.Facing;
import io.github.sosgames.engine.procgen.dungeon.common.Tile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One authored rectangular module. The base grid comes from {@code rows}; each character maps
 * through {@code legend} to a floor tile plus optional obstacle/ceiling tiles and cell flags.
 * The optional {@code obstacleRows}, {@code ceilingRows}, and {@code flagRows} grids select, per
 * cell, which legend entry supplies that layer; when a layer grid is absent the base legend
 * entry supplies it. A layer-grid entry whose legend defines no value for that layer stamps
 * {@code EMPTY_LAYER} (explicitly nothing). Generation flags are the union of the base entry's
 * flags and the flag-row entry's flags.
 */
public final class RoomTemplate {
    /** What one legend character stamps. A null obstacle/ceiling means the base row decides. */
    public record CellLegend(Tile floor, Byte obstacle, Byte ceiling, int flags) {
    }

    public final String id;
    public final int width;
    public final int height;
    /** Caller-defined role tags, for example {@code "start"}, {@code "normal"}, {@code "exit"}. */
    public final List<String> roles;
    public final double weight;
    public final boolean allowRotate;
    public final boolean allowMirror;
    public final Map<Character, CellLegend> legend;
    public final List<String> rows;
    /** Empty when the template has no separate obstacle grid. */
    public final List<String> obstacleRows;
    /** Empty when the template has no separate ceiling grid. */
    public final List<String> ceilingRows;
    /** Empty when the template has no separate flag grid. */
    public final List<String> flagRows;
    public final List<TemplateConnector> connectors;
    public final List<SubroomSlot> subroomSlots;
    /** Game-layer hints the engine ignores. */
    public final Map<String, String> metadata;

    public RoomTemplate(String id, int width, int height, List<String> roles, double weight,
            boolean allowRotate, boolean allowMirror, Map<Character, CellLegend> legend,
            List<String> rows, List<String> obstacleRows, List<String> ceilingRows,
            List<String> flagRows, List<TemplateConnector> connectors,
            List<SubroomSlot> subroomSlots, Map<String, String> metadata) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("template id must be non-empty");
        }
        if (width < 1 || height < 1) {
            throw invalid(id, "width and height must be at least 1");
        }
        if (roles == null || roles.isEmpty()) {
            throw invalid(id, "roles must be non-empty");
        }
        for (String role : roles) {
            if (role == null || role.isBlank()) {
                throw invalid(id, "role must be non-blank");
            }
        }
        if (!(weight > 0) || Double.isInfinite(weight)) {
            throw invalid(id, "weight must be a positive number");
        }
        if (legend == null || legend.isEmpty()) {
            throw invalid(id, "legend must be non-empty");
        }
        for (Map.Entry<Character, CellLegend> entry : legend.entrySet()) {
            if (entry.getValue() == null || entry.getValue().floor() == null) {
                throw invalid(id, "legend '" + entry.getKey() + "' needs a floor tile");
            }
        }
        this.id = id;
        this.width = width;
        this.height = height;
        this.roles = List.copyOf(roles);
        this.weight = weight;
        this.allowRotate = allowRotate;
        this.allowMirror = allowMirror;
        this.legend = Collections.unmodifiableMap(new TreeMap<>(legend));
        this.rows = checkedGrid(id, "rows", rows, width, height, legend, true);
        this.obstacleRows = checkedGrid(id, "obstacleRows", obstacleRows, width, height, legend, false);
        this.ceilingRows = checkedGrid(id, "ceilingRows", ceilingRows, width, height, legend, false);
        this.flagRows = checkedGrid(id, "flagRows", flagRows, width, height, legend, false);
        this.connectors = connectors == null ? List.of() : List.copyOf(connectors);
        for (TemplateConnector connector : this.connectors) {
            checkConnector(id, connector, width, height);
        }
        this.subroomSlots = subroomSlots == null ? List.of() : List.copyOf(subroomSlots);
        checkSlots(id, this.subroomSlots, width, height);
        this.metadata = metadata == null ? Map.of()
                : Collections.unmodifiableMap(new TreeMap<>(metadata));
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    private List<String> checkedGrid(String id, String name, List<String> grid, int width, int height,
            Map<Character, CellLegend> legend, boolean required) {
        if (grid == null || grid.isEmpty()) {
            if (required) {
                throw invalid(id, name + " is required");
            }
            return List.of();
        }
        if (grid.size() != height) {
            throw invalid(id, name + " has " + grid.size() + " rows, expected " + height);
        }
        for (int y = 0; y < grid.size(); y++) {
            String row = grid.get(y);
            if (row == null || row.length() != width) {
                throw invalid(id, name + " row " + y + " must be " + width + " characters");
            }
            for (int x = 0; x < width; x++) {
                char c = row.charAt(x);
                if (!legend.containsKey(c)) {
                    throw invalid(id, name + " character '" + c + "' at " + x + "," + y
                            + " is not in the legend");
                }
            }
        }
        return List.copyOf(grid);
    }

    private void checkConnector(String id, TemplateConnector connector, int width, int height) {
        if (connector.edge == null || connector.edge == Facing.NONE) {
            throw invalid(id, "connector '" + connector.id + "' needs a NORTH, SOUTH, EAST, or WEST edge");
        }
        int edgeLength = connector.edge == Facing.N || connector.edge == Facing.S ? width : height;
        if (connector.width < 1) {
            throw invalid(id, "connector '" + connector.id + "' width must be at least 1");
        }
        if (connector.offset < 0 || connector.offset + connector.width > edgeLength) {
            throw invalid(id, "connector '" + connector.id + "' span " + connector.offset + "+"
                    + connector.width + " does not fit its edge of " + edgeLength);
        }
    }

    private void checkSlots(String id, List<SubroomSlot> slots, int width, int height) {
        for (SubroomSlot slot : slots) {
            if (slot.role == null || slot.role.isBlank()) {
                throw invalid(id, "subroom slot '" + slot.id + "' needs a role");
            }
            if (slot.x < 0 || slot.y < 0 || slot.width < 1 || slot.height < 1
                    || slot.x + slot.width > width || slot.y + slot.height > height) {
                throw invalid(id, "subroom slot '" + slot.id + "' at " + slot.x + "," + slot.y
                        + " " + slot.width + "x" + slot.height + " does not fit in " + width + "x" + height);
            }
        }
        for (int i = 0; i < slots.size(); i++) {
            for (int j = i + 1; j < slots.size(); j++) {
                SubroomSlot a = slots.get(i);
                SubroomSlot b = slots.get(j);
                boolean overlap = a.x < b.x + b.width && b.x < a.x + a.width
                        && a.y < b.y + b.height && b.y < a.y + a.height;
                if (overlap) {
                    throw invalid(id, "subroom slots '" + a.id + "' and '" + b.id + "' overlap");
                }
            }
        }
    }

    static IllegalArgumentException invalid(String id, String message) {
        return new IllegalArgumentException("template '" + id + "': " + message);
    }

    /** Defensive copy helper for transform code. */
    static List<String> copyRows(List<String> rows) {
        return new ArrayList<>(rows);
    }
}
