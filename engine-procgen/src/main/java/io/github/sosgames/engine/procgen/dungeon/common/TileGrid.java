package io.github.sosgames.engine.procgen.dungeon.common;

/**
 * Row-major grid. Index of (x, y) is y * width + x. y grows downward.
 *
 * <p>The floor layer is aliased directly to the cell array, so the original single-layer
 * {@code get}/{@code set} API stays zero-overhead. Obstacle and ceiling layers plus the per-cell
 * flag mask are allocated lazily on first write; reads on an unallocated layer return
 * {@link #EMPTY_LAYER} (or 0 flags), so a plain dungeon costs no extra memory.
 */
public final class TileGrid {
    /** Skip spawning actors on a flagged cell. */
    public static final int FLAG_NO_SPAWN = 1 << 0;
    /** Skip placing hazards or traps on a flagged cell. */
    public static final int FLAG_NO_HAZARD = 1 << 1;
    /** Skip placing items or pickups on a flagged cell. */
    public static final int FLAG_NO_PICKUP = 1 << 2;
    /** The cell should not be carved or modified by destructible-wall systems. */
    public static final int FLAG_NO_DIG = 1 << 3;
    /** The cell has no overhead covering: open sky, a shaft, or a hole. */
    public static final int FLAG_OPEN_CEILING = 1 << 4;
    /** The cell belongs to a protected start, exit, or authored structure. */
    public static final int FLAG_PROTECTED = 1 << 5;

    /** Layer value meaning "nothing here". Distinct from {@code Tile.WALL} (code 0). */
    public static final byte EMPTY_LAYER = -1;

    public final int width;
    public final int height;
    private final byte[] cells;
    private byte[] obstacle;
    private byte[] ceiling;
    private int[] flags;

    public TileGrid(int width, int height) {
        this.width = width;
        this.height = height;
        this.cells = new byte[width * height];
    }

    public int index(int x, int y) {
        return y * width + x;
    }

    public int x(int index) {
        return index % width;
    }

    public int y(int index) {
        return index / width;
    }

    public boolean inBounds(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    public Tile get(int x, int y) {
        return Tile.from(cells[index(x, y)]);
    }

    public Tile get(int index) {
        return Tile.from(cells[index]);
    }

    public void set(int x, int y, Tile tile) {
        cells[index(x, y)] = tile.code;
    }

    public void set(int index, Tile tile) {
        cells[index] = tile.code;
    }

    /** Layer code at a cell, or {@link #EMPTY_LAYER} when that optional layer was never written. */
    public byte getLayer(TileLayer layer, int x, int y) {
        return getLayer(layer, index(x, y));
    }

    public byte getLayer(TileLayer layer, int index) {
        return switch (layer) {
            case FLOOR -> cells[index];
            case OBSTACLE -> obstacle == null ? EMPTY_LAYER : obstacle[index];
            case CEILING -> ceiling == null ? EMPTY_LAYER : ceiling[index];
        };
    }

    public void setLayer(TileLayer layer, int x, int y, byte code) {
        setLayer(layer, index(x, y), code);
    }

    public void setLayer(TileLayer layer, int index, byte code) {
        switch (layer) {
            case FLOOR -> cells[index] = code;
            case OBSTACLE -> {
                if (obstacle == null) {
                    obstacle = emptyLayer();
                }
                obstacle[index] = code;
            }
            case CEILING -> {
                if (ceiling == null) {
                    ceiling = emptyLayer();
                }
                ceiling[index] = code;
            }
        }
    }

    /** Flag mask at a cell, or 0 when no flags were ever written. Bits 16 and up are caller-defined. */
    public int getFlags(int x, int y) {
        return getFlags(index(x, y));
    }

    public int getFlags(int index) {
        return flags == null ? 0 : flags[index];
    }

    public boolean hasFlag(int x, int y, int mask) {
        return (getFlags(x, y) & mask) == mask;
    }

    public boolean hasFlag(int index, int mask) {
        return (getFlags(index) & mask) == mask;
    }

    public void addFlags(int x, int y, int mask) {
        addFlags(index(x, y), mask);
    }

    public void addFlags(int index, int mask) {
        if (flags == null) {
            flags = new int[cells.length];
        }
        flags[index] |= mask;
    }

    public void clearFlags(int x, int y, int mask) {
        clearFlags(index(x, y), mask);
    }

    public void clearFlags(int index, int mask) {
        if (flags != null) {
            flags[index] &= ~mask;
        }
    }

    public void setFlags(int x, int y, int mask) {
        setFlags(index(x, y), mask);
    }

    public void setFlags(int index, int mask) {
        if (flags == null) {
            flags = new int[cells.length];
        }
        flags[index] = mask;
    }

    /** True once any optional layer (obstacle or ceiling) has been written. */
    public boolean hasOptionalLayers() {
        return obstacle != null || ceiling != null;
    }

    /** True once any cell flags have been written. */
    public boolean hasFlags() {
        return flags != null;
    }

    private byte[] emptyLayer() {
        byte[] layer = new byte[cells.length];
        java.util.Arrays.fill(layer, EMPTY_LAYER);
        return layer;
    }
}
