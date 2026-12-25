package io.github.sosgames.engine.procgen.dungeon.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class EntranceExitPlacerTest {
    /** Chain R0-R1-R2 plus R1-R3. Hops from R0: R1=1, R2=2, R3=2. R3 is the quadrant opposite R0. */
    private record Scenario(TileGrid grid, List<Room> rooms, RoomGraph graph) {
    }

    @Test
    void defaultsPlaceUpInFirstRoomAndDownAtFarthestHops() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph());
        assertEquals(s.grid().index(3, 3), stairs[0]);
        assertEquals(Tile.STAIRS_UP, s.grid().get(stairs[0]));
        assertEquals(Tile.STAIRS_DOWN, s.grid().get(stairs[1]));
        assertTrue(s.rooms().get(2).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])),
                "tie at 2 hops keeps the earlier room");
    }

    @Test
    void excludedExitTagSkipsRoom() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of("no-exit"), Set.of());
        PlacementRules rules = PlacementRules.builder().excludedExitTags(Set.of("no-exit")).build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(3).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])));
    }

    @Test
    void minGraphHopsFallsBackToFarthestWhenNothingQualifies() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of("no-exit"), Set.of("no-exit"));
        PlacementRules rules = PlacementRules.builder()
                .excludedExitTags(Set.of("no-exit"))
                .minGraphHops(5)
                .build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(1).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])));
    }

    @Test
    void minGraphHopsRestrictsToQualifyingRooms() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().minGraphHops(2).build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertEquals(2, s.graph().hops(0, roomAt(s, stairs[1]).id));
    }

    @Test
    void oppositeQuadrantBeatsListOrder() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().requireOppositeQuadrant(true).build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(3).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])),
                "SE room is opposite the NW start room");
    }

    @Test
    void oppositeQuadrantFallsBackWhenNoOppositeRoomExists() {
        Scenario s = scenario(Set.of(), Set.of("no-exit"), Set.of(), Set.of("no-exit"));
        PlacementRules rules = PlacementRules.builder()
                .requireOppositeQuadrant(true)
                .excludedExitTags(Set.of("no-exit"))
                .build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(2).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])));
    }

    @Test
    void excludedStartTagSkipsFirstRoom() {
        Scenario s = scenario(Set.of("no-start"), Set.of(), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().excludedStartTags(Set.of("no-start")).build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(1).contains(s.grid().x(stairs[0]), s.grid().y(stairs[0])));
    }

    @Test
    void borderBufferPushesStartInward() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().borderBuffer(4).build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertEquals(4, s.grid().x(stairs[0]));
        assertEquals(4, s.grid().y(stairs[0]));
    }

    @Test
    void largeBorderBufferMovesStartToNextRoom() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().borderBuffer(8).build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(1).contains(s.grid().x(stairs[0]), s.grid().y(stairs[0])));
    }

    @Test
    void singleRoomFallbackDependsOnRules() {
        Scenario withFallback = singleRoom();
        int[] stairs = EntranceExitPlacer.place(withFallback.grid(), withFallback.rooms(), withFallback.graph());
        assertTrue(stairs[1] >= 0 && stairs[1] != stairs[0]);
        assertEquals(Tile.STAIRS_DOWN, withFallback.grid().get(stairs[1]));

        Scenario strict = singleRoom();
        PlacementRules rules = PlacementRules.builder().allowSameRoomFallback(false).build();
        int[] strictStairs = EntranceExitPlacer.place(strict.grid(), strict.rooms(), strict.graph(), rules);
        assertTrue(strictStairs[0] >= 0);
        assertEquals(-1, strictStairs[1]);
    }

    @Test
    void connectivityReportValidatesPlacedStairs() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph());
        ConnectivityReport report = ConnectivityReport.check(s.grid(), s.rooms(), s.graph(), stairs[0], stairs[1]);
        assertTrue(report.ok());
        assertEquals(0, report.startRoom);

        ConnectivityReport badExit = ConnectivityReport.check(s.grid(), s.rooms(), s.graph(), stairs[0], -1);
        assertFalse(badExit.exitCellValid);
        assertFalse(badExit.ok());

        ConnectivityReport tightBorder = ConnectivityReport.check(
                s.grid(), s.rooms(), s.graph(), stairs[0], stairs[1], 5);
        assertFalse(tightBorder.startBorderSafe);
    }

    @Test
    void connectivityReportSeesIsolatedRoom() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        s.rooms().add(new Room(4, 2, 13, 6, 5));
        fill(s.grid(), 2, 13, 6, 5, Tile.ROOM_FLOOR);
        RoomGraph graph = RoomGraph.derive(s.grid(), s.rooms());
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), graph);
        ConnectivityReport report = ConnectivityReport.check(s.grid(), s.rooms(), graph, stairs[0], stairs[1]);
        assertTrue(report.startCellValid);
        assertFalse(report.allReachable);
        assertFalse(report.ok());
    }

    @Test
    void preferredExitTagBeatsDeeperRoom() {
        Scenario s = scenario(Set.of(), Set.of("exit"), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().preferredExitTag("exit").build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(1).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])),
                "tagged room at 1 hop beats deeper rooms");
        assertEquals(Tile.STAIRS_DOWN, s.grid().get(stairs[1]));
    }

    @Test
    void preferredExitTagFallsBackWhenNoTaggedRoom() {
        Scenario s = scenario(Set.of(), Set.of(), Set.of(), Set.of());
        PlacementRules rules = PlacementRules.builder().preferredExitTag("exit").build();
        int[] stairs = EntranceExitPlacer.place(s.grid(), s.rooms(), s.graph(), rules);
        assertTrue(s.rooms().get(2).contains(s.grid().x(stairs[1]), s.grid().y(stairs[1])),
                "normal furthest-room selection");
    }

    @Test
    void preferredExitTagDefaultsToNull() {
        assertNull(PlacementRules.defaults().preferredExitTag);
        assertNull(PlacementRules.builder().build().preferredExitTag);
    }

    private static Room roomAt(Scenario s, int cell) {
        int x = s.grid().x(cell);
        int y = s.grid().y(cell);
        for (Room room : s.rooms()) {
            if (room.contains(x, y)) {
                return room;
            }
        }
        throw new AssertionError("no room at cell " + cell);
    }

    private static Scenario scenario(Set<String> tags0, Set<String> tags1, Set<String> tags2, Set<String> tags3) {
        TileGrid grid = new TileGrid(34, 20);
        List<Room> rooms = new ArrayList<>(List.of(
                new Room(0, 2, 2, 6, 5, false, false, tags0),
                new Room(1, 14, 8, 6, 5, false, false, tags1),
                new Room(2, 26, 2, 6, 5, false, false, tags2),
                new Room(3, 26, 13, 6, 5, false, false, tags3)));
        for (Room room : rooms) {
            fill(grid, room.x, room.y, room.width, room.height, Tile.ROOM_FLOOR);
        }
        carve(grid, 7, 4, 14, 4);
        carve(grid, 14, 4, 14, 8);
        carve(grid, 19, 10, 26, 10);
        carve(grid, 26, 10, 26, 6);
        carve(grid, 26, 10, 26, 13);
        return new Scenario(grid, rooms, RoomGraph.derive(grid, rooms));
    }

    private static Scenario singleRoom() {
        TileGrid grid = new TileGrid(12, 12);
        Room room = new Room(0, 2, 2, 6, 6);
        fill(grid, 2, 2, 6, 6, Tile.ROOM_FLOOR);
        List<Room> rooms = List.of(room);
        return new Scenario(grid, rooms, RoomGraph.derive(grid, rooms));
    }

    private static void fill(TileGrid grid, int x, int y, int width, int height, Tile tile) {
        for (int yy = y; yy < y + height; yy++) {
            for (int xx = x; xx < x + width; xx++) {
                grid.set(xx, yy, tile);
            }
        }
    }

    private static void carve(TileGrid grid, int x1, int y1, int x2, int y2) {
        int x = x1;
        int y = y1;
        while (true) {
            if (grid.get(x, y) != Tile.ROOM_FLOOR) {
                grid.set(x, y, Tile.CORRIDOR_FLOOR);
            }
            if (x == x2 && y == y2) {
                return;
            }
            if (x != x2) {
                x += Integer.signum(x2 - x);
            } else {
                y += Integer.signum(y2 - y);
            }
        }
    }
}
