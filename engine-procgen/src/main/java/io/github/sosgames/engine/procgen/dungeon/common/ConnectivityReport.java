package io.github.sosgames.engine.procgen.dungeon.common;

import java.util.List;

/** Result of checking a placed start and exit against the room graph. */
public final class ConnectivityReport {
    /** Start cell is in bounds and walkable. */
    public final boolean startCellValid;
    /** Exit cell is in bounds and walkable. */
    public final boolean exitCellValid;
    /** The start room sits inside the border margin. */
    public final boolean startBorderSafe;
    /** Every non-secret, non-locked room is reachable from the start room. */
    public final boolean allReachable;
    /** Room holding the start cell, or -1. */
    public final int startRoom;
    /** Room holding the exit cell, or -1. */
    public final int exitRoom;

    private ConnectivityReport(boolean startCellValid, boolean exitCellValid, boolean startBorderSafe,
            boolean allReachable, int startRoom, int exitRoom) {
        this.startCellValid = startCellValid;
        this.exitCellValid = exitCellValid;
        this.startBorderSafe = startBorderSafe;
        this.allReachable = allReachable;
        this.startRoom = startRoom;
        this.exitRoom = exitRoom;
    }

    public boolean ok() {
        return startCellValid && exitCellValid && startBorderSafe && allReachable;
    }

    public static ConnectivityReport check(TileGrid grid, List<Room> rooms, RoomGraph graph,
            int startCell, int exitCell) {
        return check(grid, rooms, graph, startCell, exitCell, 0);
    }

    public static ConnectivityReport check(TileGrid grid, List<Room> rooms, RoomGraph graph,
            int startCell, int exitCell, int borderBuffer) {
        boolean startValid = cellValid(grid, startCell);
        boolean exitValid = cellValid(grid, exitCell);
        Room start = roomAt(grid, rooms, startCell);
        Room exit = roomAt(grid, rooms, exitCell);
        boolean borderSafe = start != null
                ? checkStartBorder(grid, start, borderBuffer)
                : startCell >= 0 && startCell < grid.width * grid.height
                        && EntranceExitPlacer.insideBorder(grid, grid.x(startCell), grid.y(startCell), borderBuffer);
        boolean reachable = false;
        if (start != null) {
            reachable = true;
            for (Room room : rooms) {
                if (room.secret || room.locked) {
                    continue;
                }
                if (graph.hops(start.id, room.id) < 0) {
                    reachable = false;
                    break;
                }
            }
        }
        return new ConnectivityReport(startValid, exitValid, borderSafe, reachable,
                start == null ? -1 : start.id, exit == null ? -1 : exit.id);
    }

    /** True when the room's bounding box stays at least {@code buffer} tiles inside the grid edge. */
    public static boolean checkStartBorder(TileGrid grid, Room room, int buffer) {
        return room.x >= buffer && room.y >= buffer
                && room.x + room.width <= grid.width - buffer
                && room.y + room.height <= grid.height - buffer;
    }

    private static boolean cellValid(TileGrid grid, int cell) {
        return cell >= 0 && cell < grid.width * grid.height && grid.get(cell).isOpen();
    }

    private static Room roomAt(TileGrid grid, List<Room> rooms, int cell) {
        if (cell < 0 || cell >= grid.width * grid.height) {
            return null;
        }
        int x = grid.x(cell);
        int y = grid.y(cell);
        for (Room room : rooms) {
            if (room.contains(x, y)) {
                return room;
            }
        }
        return null;
    }
}
