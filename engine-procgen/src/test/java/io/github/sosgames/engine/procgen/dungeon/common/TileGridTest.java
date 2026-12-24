package io.github.sosgames.engine.procgen.dungeon.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class TileGridTest {
    @Test
    void floorLayerAliasesTheCellArray() {
        TileGrid grid = new TileGrid(4, 3);
        grid.set(1, 1, Tile.ROOM_FLOOR);
        assertEquals(Tile.ROOM_FLOOR.code, grid.getLayer(TileLayer.FLOOR, 1, 1));
        grid.setLayer(TileLayer.FLOOR, 2, 1, Tile.WATER.code);
        assertEquals(Tile.WATER, grid.get(2, 1));
        assertEquals(Tile.WATER, grid.get(2, 1));
    }

    @Test
    void unallocatedLayersReadEmptyAndFlagsReadZero() {
        TileGrid grid = new TileGrid(4, 3);
        assertEquals(TileGrid.EMPTY_LAYER, grid.getLayer(TileLayer.OBSTACLE, 0, 0));
        assertEquals(TileGrid.EMPTY_LAYER, grid.getLayer(TileLayer.CEILING, 3, 2));
        assertEquals(0, grid.getFlags(1, 1));
        assertFalse(grid.hasOptionalLayers());
        assertFalse(grid.hasFlags());
    }

    @Test
    void optionalLayersDoNotTouchFloorOrEachOther() {
        TileGrid grid = new TileGrid(4, 3);
        grid.set(1, 1, Tile.ROOM_FLOOR);
        grid.setLayer(TileLayer.OBSTACLE, 1, 1, Tile.WALL.code);
        assertEquals(Tile.ROOM_FLOOR, grid.get(1, 1));
        assertEquals(Tile.WALL.code, grid.getLayer(TileLayer.OBSTACLE, 1, 1));
        assertEquals(TileGrid.EMPTY_LAYER, grid.getLayer(TileLayer.CEILING, 1, 1));
        assertTrue(grid.hasOptionalLayers());
        assertFalse(grid.hasFlags());

        grid.setLayer(TileLayer.CEILING, grid.index(1, 1), TileGrid.EMPTY_LAYER);
        assertEquals(TileGrid.EMPTY_LAYER, grid.getLayer(TileLayer.CEILING, 1, 1));
        assertEquals(Tile.WALL.code, grid.getLayer(TileLayer.OBSTACLE, 1, 1));
    }

    @Test
    void flagsRoundTripIncludingHighBits() {
        TileGrid grid = new TileGrid(4, 3);
        int high = 1 << 31;
        grid.addFlags(2, 2, TileGrid.FLAG_NO_SPAWN | TileGrid.FLAG_PROTECTED | high);
        assertEquals(TileGrid.FLAG_NO_SPAWN | TileGrid.FLAG_PROTECTED | high, grid.getFlags(2, 2));
        assertTrue(grid.hasFlag(2, 2, TileGrid.FLAG_NO_SPAWN));
        assertTrue(grid.hasFlag(2, 2, TileGrid.FLAG_NO_SPAWN | high));
        assertFalse(grid.hasFlag(2, 2, TileGrid.FLAG_NO_DIG));
        assertTrue(grid.hasFlags());

        grid.clearFlags(2, 2, TileGrid.FLAG_NO_SPAWN);
        assertEquals(TileGrid.FLAG_PROTECTED | high, grid.getFlags(2, 2));

        grid.setFlags(grid.index(2, 2), TileGrid.FLAG_NO_DIG);
        assertEquals(TileGrid.FLAG_NO_DIG, grid.getFlags(2, 2));
        assertEquals(0, grid.getFlags(0, 0));
    }

    @Test
    void roomTagsDefaultEmptyAndRoundTrip() {
        Room plain = new Room(0, 1, 1, 3, 3);
        assertTrue(plain.tags().isEmpty());
        assertFalse(plain.hasTag("start"));

        Room tagged = new Room(1, 0, 0, 3, 3, false, false, new LinkedHashSet<>(List.of("start", "branch")));
        assertEquals(Set.of("start", "branch"), tagged.tags());
        assertTrue(tagged.hasTag("start"));
        assertFalse(tagged.hasTag("exit"));

        Room parts = new Room(2, new int[][] {{0, 0, 3, 3}, {3, 1, 2, 2}}, false, false, Set.of("exit"));
        assertTrue(parts.hasTag("exit"));
        assertEquals(0, parts.x);
        assertEquals(5, parts.width);
    }
}
