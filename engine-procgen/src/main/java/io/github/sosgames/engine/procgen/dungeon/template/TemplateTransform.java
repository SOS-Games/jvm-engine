package io.github.sosgames.engine.procgen.dungeon.template;

import io.github.sosgames.engine.procgen.dungeon.common.Facing;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure rotations and mirrors of a {@link RoomTemplate}. Grids, connector edges and offsets,
 * and subroom slot rectangles all move together, so the result is itself a valid template:
 * four clockwise quarter turns return the original byte for byte.
 */
public final class TemplateTransform {
    private TemplateTransform() {
    }

    /** One clockwise quarter turn (screen coordinates, y down): north edge becomes east. */
    public static RoomTemplate rotate90(RoomTemplate template) {
        int w = template.width;
        int h = template.height;
        List<TemplateConnector> connectors = new ArrayList<>();
        for (TemplateConnector c : template.connectors) {
            Facing edge;
            int offset;
            switch (c.edge) {
                case N -> {
                    edge = Facing.E;
                    offset = c.offset;
                }
                case E -> {
                    edge = Facing.S;
                    offset = h - c.width - c.offset;
                }
                case S -> {
                    edge = Facing.W;
                    offset = c.offset;
                }
                case W -> {
                    edge = Facing.N;
                    offset = h - c.width - c.offset;
                }
                default -> throw new IllegalStateException("bad edge");
            }
            connectors.add(new TemplateConnector(c.id, edge, offset, c.width, c.group, c.required));
        }
        List<SubroomSlot> slots = new ArrayList<>();
        for (SubroomSlot s : template.subroomSlots) {
            slots.add(new SubroomSlot(s.id, h - s.y - s.height, s.x, s.height, s.width, s.role,
                    s.optional, s.allowRotate, s.allowMirror));
        }
        return new RoomTemplate(template.id, h, w, template.roles, template.weight,
                template.allowRotate, template.allowMirror, template.legend,
                rotateGrid(template.rows), rotateGrid(template.obstacleRows),
                rotateGrid(template.ceilingRows), rotateGrid(template.flagRows),
                connectors, slots, template.metadata);
    }

    /** Flip left-right: x becomes width-1-x. North and south edges swap their offsets end to end. */
    public static RoomTemplate mirrorHorizontal(RoomTemplate template) {
        int w = template.width;
        List<TemplateConnector> connectors = new ArrayList<>();
        for (TemplateConnector c : template.connectors) {
            Facing edge;
            int offset;
            switch (c.edge) {
                case N, S -> {
                    edge = c.edge;
                    offset = w - c.width - c.offset;
                }
                case E -> {
                    edge = Facing.W;
                    offset = c.offset;
                }
                case W -> {
                    edge = Facing.E;
                    offset = c.offset;
                }
                default -> throw new IllegalStateException("bad edge");
            }
            connectors.add(new TemplateConnector(c.id, edge, offset, c.width, c.group, c.required));
        }
        List<SubroomSlot> slots = new ArrayList<>();
        for (SubroomSlot s : template.subroomSlots) {
            slots.add(new SubroomSlot(s.id, w - s.x - s.width, s.y, s.width, s.height, s.role,
                    s.optional, s.allowRotate, s.allowMirror));
        }
        return new RoomTemplate(template.id, w, template.height, template.roles, template.weight,
                template.allowRotate, template.allowMirror, template.legend,
                mirrorGridHorizontal(template.rows), mirrorGridHorizontal(template.obstacleRows),
                mirrorGridHorizontal(template.ceilingRows), mirrorGridHorizontal(template.flagRows),
                connectors, slots, template.metadata);
    }

    /** Flip top-bottom: y becomes height-1-y. East and west edges swap their offsets end to end. */
    public static RoomTemplate mirrorVertical(RoomTemplate template) {
        int h = template.height;
        List<TemplateConnector> connectors = new ArrayList<>();
        for (TemplateConnector c : template.connectors) {
            Facing edge;
            int offset;
            switch (c.edge) {
                case N -> {
                    edge = Facing.S;
                    offset = c.offset;
                }
                case S -> {
                    edge = Facing.N;
                    offset = c.offset;
                }
                case E, W -> {
                    edge = c.edge;
                    offset = h - c.width - c.offset;
                }
                default -> throw new IllegalStateException("bad edge");
            }
            connectors.add(new TemplateConnector(c.id, edge, offset, c.width, c.group, c.required));
        }
        List<SubroomSlot> slots = new ArrayList<>();
        for (SubroomSlot s : template.subroomSlots) {
            slots.add(new SubroomSlot(s.id, s.x, h - s.y - s.height, s.width, s.height, s.role,
                    s.optional, s.allowRotate, s.allowMirror));
        }
        return new RoomTemplate(template.id, template.width, h, template.roles, template.weight,
                template.allowRotate, template.allowMirror, template.legend,
                mirrorGridVertical(template.rows), mirrorGridVertical(template.obstacleRows),
                mirrorGridVertical(template.ceilingRows), mirrorGridVertical(template.flagRows),
                connectors, slots, template.metadata);
    }

    /**
     * Applies the horizontal mirror, then the vertical mirror, then {@code rotations}
     * clockwise quarter turns (taken mod 4).
     */
    public static RoomTemplate transform(RoomTemplate template, int rotations, boolean flipHorizontal,
            boolean flipVertical) {
        RoomTemplate out = template;
        if (flipHorizontal) {
            out = mirrorHorizontal(out);
        }
        if (flipVertical) {
            out = mirrorVertical(out);
        }
        int turns = Math.floorMod(rotations, 4);
        for (int i = 0; i < turns; i++) {
            out = rotate90(out);
        }
        return out;
    }

    private static List<String> rotateGrid(List<String> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        int h = rows.size();
        int w = rows.get(0).length();
        char[][] out = new char[w][h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out[x][h - 1 - y] = rows.get(y).charAt(x);
            }
        }
        List<String> result = new ArrayList<>(w);
        for (char[] row : out) {
            result.add(new String(row));
        }
        return result;
    }

    private static List<String> mirrorGridHorizontal(List<String> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>(rows.size());
        for (String row : rows) {
            result.add(new StringBuilder(row).reverse().toString());
        }
        return result;
    }

    private static List<String> mirrorGridVertical(List<String> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>(rows.size());
        for (int i = rows.size() - 1; i >= 0; i--) {
            result.add(rows.get(i));
        }
        return result;
    }
}
