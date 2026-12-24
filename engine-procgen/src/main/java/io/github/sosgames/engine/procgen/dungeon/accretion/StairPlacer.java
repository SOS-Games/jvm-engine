package io.github.sosgames.engine.procgen.dungeon.accretion;

import io.github.sosgames.engine.procgen.dungeon.common.EntranceExitPlacer;
import io.github.sosgames.engine.procgen.dungeon.common.Room;
import io.github.sosgames.engine.procgen.dungeon.common.RoomGraph;
import io.github.sosgames.engine.procgen.dungeon.common.TileGrid;

import java.util.List;

/**
 * Up stairs go in the first open room. Down stairs go in the open room furthest from them
 * along the room graph. Locked and secret rooms are skipped. The stair cell needs a 3×3 of
 * open floor so an arrival is not jammed against a wall.
 *
 * <p>Delegates to {@link EntranceExitPlacer} with default {@code PlacementRules}; the shared
 * implementation lives in {@code dungeon.common} so every layout style places stairs the same way.
 */
public final class StairPlacer {
    private StairPlacer() {
    }

    public static int[] place(TileGrid grid, List<Room> rooms, RoomGraph graph) {
        return EntranceExitPlacer.place(grid, rooms, graph);
    }
}
