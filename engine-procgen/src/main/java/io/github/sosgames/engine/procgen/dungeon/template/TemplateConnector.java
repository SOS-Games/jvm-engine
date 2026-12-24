package io.github.sosgames.engine.procgen.dungeon.template;

import io.github.sosgames.engine.procgen.dungeon.common.Facing;

/**
 * A doorway attachment point on a template boundary. {@code offset} is the tile offset along
 * the edge from its top (EAST/WEST) or left (NORTH/SOUTH) end; {@code width} is the doorway
 * span in tiles. Two connectors pair when their edges face each other, widths match, and
 * groups match (an empty group matches any). A {@code required} connector must be paired or
 * generation fails.
 */
public final class TemplateConnector {
    public final String id;
    public final Facing edge;
    public final int offset;
    public final int width;
    public final String group;
    public final boolean required;

    public TemplateConnector(String id, Facing edge, int offset, int width, String group, boolean required) {
        this.id = id == null ? "" : id;
        this.edge = edge;
        this.offset = offset;
        this.width = width;
        this.group = group == null ? "" : group;
        this.required = required;
    }

    /** The facing a partner connector must have: north pairs with south, east with west. */
    public Facing oppositeEdge() {
        return switch (edge) {
            case N -> Facing.S;
            case S -> Facing.N;
            case E -> Facing.W;
            case W -> Facing.E;
            case NONE -> Facing.NONE;
        };
    }

    /** Local cell of the connector's first tile on a template of the given size. */
    public int[] firstCell(int templateWidth, int templateHeight) {
        return switch (edge) {
            case N -> new int[] {offset, 0};
            case S -> new int[] {offset, templateHeight - 1};
            case E -> new int[] {templateWidth - 1, offset};
            case W -> new int[] {0, offset};
            case NONE -> throw new IllegalStateException("no edge");
        };
    }

    /** Local cells the connector spans, in order along the edge. */
    public int[][] cells(int templateWidth, int templateHeight) {
        int[] first = firstCell(templateWidth, templateHeight);
        int[][] cells = new int[width][2];
        for (int i = 0; i < width; i++) {
            cells[i][0] = edge == Facing.E || edge == Facing.W ? first[0] : first[0] + i;
            cells[i][1] = edge == Facing.E || edge == Facing.W ? first[1] + i : first[1];
        }
        return cells;
    }

    static boolean groupsCompatible(String a, String b) {
        return a.isEmpty() || b.isEmpty() || a.equals(b);
    }
}
