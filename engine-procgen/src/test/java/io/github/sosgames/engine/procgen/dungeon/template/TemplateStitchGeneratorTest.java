package io.github.sosgames.engine.procgen.dungeon.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sosgames.engine.procgen.dungeon.LayoutConfig;
import io.github.sosgames.engine.procgen.dungeon.LayoutGenerator;
import io.github.sosgames.engine.procgen.dungeon.Layouts;
import io.github.sosgames.engine.procgen.dungeon.common.AsciiMap;
import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;
import io.github.sosgames.engine.procgen.dungeon.common.Room;
import io.github.sosgames.engine.procgen.dungeon.common.Tile;
import io.github.sosgames.engine.procgen.dungeon.common.TileGrid;
import io.github.sosgames.engine.procgen.dungeon.common.TileLayer;

import java.util.List;

import org.junit.jupiter.api.Test;

class TemplateStitchGeneratorTest {
    private static final LayoutConfig MAP = new LayoutConfig(64, 32, 10, 3, 3, 3, 3, 1, 0.2);

    private static TemplateLibrary library() {
        return TemplateLibrary.loadClasspath(
                "templates/stitch_start.json",
                "templates/stitch_room.json",
                "templates/stitch_nook.json",
                "templates/stitch_exit.json");
    }

    private static TemplateStitchGenerator generator() {
        return new TemplateStitchGenerator(TemplateStitchConfig.builder(library()).maxRooms(4).build());
    }

    @Test
    void sameSeedProducesTheSameDungeon() {
        TemplateStitchGenerator generator = generator();
        for (long seed = 1; seed <= 5; seed++) {
            Dungeon first = generator.generate(MAP, seed);
            Dungeon second = generator.generate(MAP, seed);
            assertEquals(AsciiMap.render(first), AsciiMap.render(second), "seed " + seed);
            assertEquals(first.stairsUp, second.stairsUp, "seed " + seed);
            assertEquals(first.stairsDown, second.stairsDown, "seed " + seed);
            assertEquals(first.rooms.size(), second.rooms.size(), "seed " + seed);
            for (int i = 0; i < first.rooms.size(); i++) {
                assertEquals(first.rooms.get(i).tags(), second.rooms.get(i).tags(), "seed " + seed);
            }
            assertSameLayers(first.grid, second.grid, "seed " + seed);
        }
    }

    @Test
    void stitchedDungeonsStayConnectedAcrossSeeds() {
        TemplateStitchGenerator generator = generator();
        for (int seed = 1; seed <= 30; seed++) {
            Dungeon dungeon = generator.generate(MAP, seed);
            String where = "seed " + seed;
            assertTrue(dungeon.rooms.size() >= 2, where + " rooms " + dungeon.rooms.size());
            assertTrue(dungeon.graph.allReachable(), where);
            assertTrue(dungeon.stairsUp >= 0 && dungeon.stairsDown >= 0
                    && dungeon.stairsUp != dungeon.stairsDown, where);
            assertEquals(Tile.STAIRS_UP, dungeon.grid.get(dungeon.stairsUp), where);
            assertEquals(Tile.STAIRS_DOWN, dungeon.grid.get(dungeon.stairsDown), where);
            assertNoDoorOpensOntoRock(dungeon.grid, where);
            assertRoomsInsideMargin(dungeon, where);
        }
    }

    @Test
    void subroomSlotsResolveAndTagTheParent() {
        TemplateStitchGenerator generator = generator();
        int resolved = 0;
        for (int seed = 1; seed <= 10; seed++) {
            Dungeon dungeon = generator.generate(MAP, seed);
            boolean anySubroom = dungeon.rooms.stream().anyMatch(room -> room.hasTag("subroom"));
            if (anySubroom) {
                resolved++;
                boolean anyProtected = false;
                for (int i = 0; i < dungeon.grid.width * dungeon.grid.height; i++) {
                    if (dungeon.grid.hasFlag(i, TileGrid.FLAG_PROTECTED)) {
                        anyProtected = true;
                        break;
                    }
                }
                assertTrue(anyProtected, "seed " + seed + " nook flags");
            }
        }
        assertTrue(resolved >= 3, "subroom resolved on " + resolved + " of 10 seeds");
    }

    @Test
    void subroomResolvesInUnrotatedRoom() {
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(subroomLibrary()).maxRooms(3).build());
        for (int seed = 1; seed <= 5; seed++) {
            Dungeon dungeon = generator.generate(MAP, seed);
            assertTrue(dungeon.rooms.size() >= 2, "seed " + seed);
            assertTrue(dungeon.rooms.stream().anyMatch(room -> room.hasTag("subroom")), "seed " + seed);
            boolean anyProtected = false;
            for (int i = 0; i < dungeon.grid.width * dungeon.grid.height; i++) {
                if (dungeon.grid.hasFlag(i, TileGrid.FLAG_PROTECTED)) {
                    anyProtected = true;
                    break;
                }
            }
            assertTrue(anyProtected, "seed " + seed + " nook flags");
        }
    }

    @Test
    void exitTemplateAttachesWhenConfigured() {
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).maxRooms(3).exitRole("exit").build());
        for (int seed = 1; seed <= 10; seed++) {
            Dungeon dungeon = generator.generate(MAP, seed);
            assertTrue(dungeon.rooms.stream().anyMatch(room -> room.hasTag("exit")),
                    "seed " + seed + " rooms=" + dungeon.rooms.size());
            assertTrue(dungeon.rooms.size() <= 3, "seed " + seed);
            assertTrue(dungeon.graph.allReachable(), "seed " + seed);
        }
    }

    @Test
    void requiredConnectorFailureThrows() {
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(requiredLibrary(true)).maxRooms(3).build());
        assertThrows(IllegalStateException.class, () -> generator.generate(MAP, 1L));
    }

    @Test
    void optionalConnectorSealsToWall() {
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(requiredLibrary(false)).maxRooms(3).build());
        Dungeon dungeon = generator.generate(MAP, 1L);
        assertEquals(1, dungeon.rooms.size());
        for (int i = 0; i < dungeon.grid.width * dungeon.grid.height; i++) {
            assertFalse(dungeon.grid.get(i) == Tile.DOOR, "unsealed door at " + i);
        }
    }

    @Test
    void missingStartRoleThrows() {
        TemplateLibrary noStart = TemplateLibrary.loadClasspath("templates/stitch_room.json");
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(noStart).build());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> generator.generate(MAP, 1L));
        assertTrue(ex.getMessage().contains("start"), ex.getMessage());
    }

    @Test
    void layoutsRegistration() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> Layouts.of("template"));
        assertTrue(ex.getMessage().contains("TemplateStitchConfig"), ex.getMessage());
        LayoutGenerator generator = Layouts.of("template",
                TemplateStitchConfig.builder(library()).maxRooms(2).build());
        assertTrue(generator instanceof TemplateStitchGenerator);
        assertThrows(IllegalArgumentException.class, () -> Layouts.of("template", null));
        assertThrows(IllegalArgumentException.class, () -> Layouts.of("bogus"));
        assertTrue(Layouts.of("corridor") != null);
        assertTrue(Layouts.of("accretion") != null);
    }

    private static TemplateLibrary subroomLibrary() {
        String legend = """
                "legend": {
                  "#": { "floor": "WALL" },
                  ".": { "floor": "ROOM_FLOOR" },
                  "D": { "floor": "DOOR" }
                },""";
        String start = """
                {
                  "id": "sub_start",
                  "width": 7,
                  "height": 5,
                  "roles": ["start"],
                  %s
                  "rows": ["#######", "#.....#", "D.....D", "#.....#", "#######"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ]
                }
                """.formatted(legend);
        String room = """
                {
                  "id": "sub_room",
                  "width": 7,
                  "height": 5,
                  "roles": ["normal"],
                  %s
                  "rows": ["#######", "#.....#", "D.....D", "#.....#", "#######"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ],
                  "subroomSlots": [
                    { "id": "nook_slot", "x": 2, "y": 2, "width": 3, "height": 1, "role": "nook", "optional": true }
                  ]
                }
                """.formatted(legend);
        String nook = """
                {
                  "id": "sub_nook",
                  "width": 3,
                  "height": 1,
                  "roles": ["nook"],
                  "legend": {
                    ".": { "floor": "ROOM_FLOOR", "flags": ["PROTECTED"] }
                  },
                  "rows": ["..."]
                }
                """;
        return TemplateLibrary.load(start, room, nook);
    }

    private static TemplateLibrary requiredLibrary(boolean required) {
        String start = """
                {
                  "id": "req_start",
                  "width": 5,
                  "height": 5,
                  "roles": ["start"],
                  "legend": {
                    "#": { "floor": "WALL" },
                    ".": { "floor": "ROOM_FLOOR" },
                    "D": { "floor": "DOOR" }
                  },
                  "rows": ["#####", "#...#", "#...D", "#...D", "#####"],
                  "connectors": [
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 2, "required": %s }
                  ]
                }
                """.formatted(required);
        String fill = """
                {
                  "id": "req_fill",
                  "width": 5,
                  "height": 5,
                  "roles": ["normal"],
                  "legend": {
                    "#": { "floor": "WALL" },
                    ".": { "floor": "ROOM_FLOOR" },
                    "D": { "floor": "DOOR" }
                  },
                  "rows": ["#####", "#...#", "D...#", "#...#", "#####"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 }
                  ]
                }
                """;
        return TemplateLibrary.load(start, fill);
    }

    private static void assertSameLayers(TileGrid a, TileGrid b, String where) {
        for (int i = 0; i < a.width * a.height; i++) {
            assertEquals(a.getLayer(TileLayer.FLOOR, i), b.getLayer(TileLayer.FLOOR, i), where + " floor " + i);
            assertEquals(a.getLayer(TileLayer.OBSTACLE, i), b.getLayer(TileLayer.OBSTACLE, i), where + " obstacle " + i);
            assertEquals(a.getLayer(TileLayer.CEILING, i), b.getLayer(TileLayer.CEILING, i), where + " ceiling " + i);
            assertEquals(a.getFlags(i), b.getFlags(i), where + " flags " + i);
        }
    }

    private static void assertNoDoorOpensOntoRock(TileGrid grid, String where) {
        int[] dx = {0, 0, -1, 1};
        int[] dy = {-1, 1, 0, 0};
        for (int y = 0; y < grid.height; y++) {
            for (int x = 0; x < grid.width; x++) {
                if (grid.get(x, y) != Tile.DOOR) {
                    continue;
                }
                for (int d = 0; d < 4; d++) {
                    int nx = x + dx[d];
                    int ny = y + dy[d];
                    assertTrue(grid.inBounds(nx, ny), where + " door at edge " + x + "," + y);
                    assertFalse(grid.get(nx, ny) == Tile.ROCK, where + " door onto rock at " + x + "," + y);
                }
            }
        }
    }

    private static void assertRoomsInsideMargin(Dungeon dungeon, String where) {
        int margin = dungeon.config.rockBorder;
        for (Room room : dungeon.rooms) {
            assertTrue(room.x >= margin && room.y >= margin
                            && room.x + room.width <= dungeon.grid.width - margin
                            && room.y + room.height <= dungeon.grid.height - margin,
                    where + " room " + room.id + " outside margin");
        }
    }
}
