package io.github.sosgames.engine.procgen.dungeon.common;

/** One layer of a {@link TileGrid} cell. The floor layer is the grid itself; the other two are optional. */
public enum TileLayer {
    /** Base terrain layer. Aliased to the grid's existing cell array. */
    FLOOR,
    /** Middle layer for objects standing on the floor, such as furniture or fixtures. */
    OBSTACLE,
    /** Upper layer for whatever covers the cell, such as a ceiling or a canopy. */
    CEILING
}
