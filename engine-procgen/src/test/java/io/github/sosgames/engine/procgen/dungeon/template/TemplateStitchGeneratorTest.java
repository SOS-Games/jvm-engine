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
    private static final LayoutConfig SQUARE = new LayoutConfig(64, 64, 10, 3, 3, 3, 3, 1, 0.2);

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

    @Test
    void spreadKnobsDefaultOffReproduceIdenticalOutput() {
        TemplateStitchConfig defaults = TemplateStitchConfig.builder(library()).maxRooms(6).build();
        assertFalse(defaults.centerStart);
        assertFalse(defaults.balanceSpread);
        assertFalse(defaults.centerResult);
        TemplateStitchGenerator plain = new TemplateStitchGenerator(defaults);
        TemplateStitchGenerator explicitOff = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).maxRooms(6)
                        .centerStart(false).balanceSpread(false).centerResult(false).build());
        for (long seed = 1; seed <= 5; seed++) {
            Dungeon first = plain.generate(SQUARE, seed);
            Dungeon second = explicitOff.generate(SQUARE, seed);
            assertEquals(AsciiMap.render(first), AsciiMap.render(second), "seed " + seed);
            assertEquals(first.stairsUp, second.stairsUp, "seed " + seed);
            assertEquals(first.stairsDown, second.stairsDown, "seed " + seed);
            assertSameLayers(first.grid, second.grid, "seed " + seed);
        }
    }

    @Test
    void centerStartLandsStartRoomAtGridCenter() {
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).maxRooms(4).centerStart(true).build());
        for (long seed = 1; seed <= 10; seed++) {
            Dungeon dungeon = generator.generate(SQUARE, seed);
            Room start = dungeon.rooms.get(0);
            assertTrue(start.hasTag("start"), "seed " + seed);
            assertTrue(Math.abs(start.centerX - SQUARE.width / 2) <= 1,
                    "seed " + seed + " centerX " + start.centerX);
            assertTrue(Math.abs(start.centerY - SQUARE.height / 2) <= 1,
                    "seed " + seed + " centerY " + start.centerY);
        }
    }

    @Test
    void balanceSpreadAndCenterResultCenterAndBalance() {
        TemplateLibrary spread = spreadLibrary();
        TemplateStitchGenerator fifo = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(spread).maxRooms(12).build());
        TemplateStitchGenerator balanced = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(spread).maxRooms(12)
                        .centerStart(true).balanceSpread(true).centerResult(true).build());
        double fifoAspect = 0;
        double balancedAspect = 0;
        int seeds = 20;
        for (long seed = 1; seed <= seeds; seed++) {
            Dungeon plain = fifo.generate(SQUARE, seed);
            Dungeon dungeon = balanced.generate(SQUARE, seed);
            assertTrue(dungeon.graph.allReachable(), "seed " + seed);
            assertTrue(dungeon.rooms.size() >= 6, "seed " + seed + " rooms " + dungeon.rooms.size());
            assertCentered(dungeon, "seed " + seed);
            fifoAspect += aspectOf(boundingBox(plain));
            balancedAspect += aspectOf(boundingBox(dungeon));
        }
        assertTrue(balancedAspect < fifoAspect,
                "balanced aspect " + balancedAspect + " should beat FIFO " + fifoAspect);
    }

    private static TemplateLibrary spreadLibrary() {
        String legend7 = """
                "legend": {
                  "#": { "floor": "WALL" },
                  ".": { "floor": "ROOM_FLOOR" },
                  "D": { "floor": "DOOR" }
                },""";
        String start = """
                {
                  "id": "spread_start",
                  "width": 7,
                  "height": 5,
                  "roles": ["start"],
                  "allowRotate": true,
                  "allowMirror": true,
                  %s
                  "rows": ["#######", "#.....#", "D.....D", "#.....#", "#######"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ]
                }
                """.formatted(legend7);
        String hall = """
                {
                  "id": "spread_hall",
                  "width": 7,
                  "height": 5,
                  "roles": ["normal"],
                  "allowRotate": true,
                  "allowMirror": true,
                  %s
                  "rows": ["#######", "#.....#", "D.....D", "#.....#", "#######"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ]
                }
                """.formatted(legend7);
        String cross = """
                {
                  "id": "spread_cross",
                  "width": 5,
                  "height": 5,
                  "roles": ["normal"],
                  "allowRotate": true,
                  "allowMirror": true,
                  "legend": {
                    "#": { "floor": "WALL" },
                    ".": { "floor": "ROOM_FLOOR" },
                    "D": { "floor": "DOOR" }
                  },
                  "rows": ["##D##", "#...#", "D...D", "#...#", "##D##"],
                  "connectors": [
                    { "id": "n", "edge": "NORTH", "offset": 2, "width": 1 },
                    { "id": "s", "edge": "SOUTH", "offset": 2, "width": 1 },
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ]
                }
                """;
        String tee = """
                {
                  "id": "spread_tee",
                  "width": 7,
                  "height": 5,
                  "roles": ["normal"],
                  "allowRotate": true,
                  "allowMirror": true,
                  %s
                  "rows": ["###D###", "#.....#", "D.....D", "#.....#", "#######"],
                  "connectors": [
                    { "id": "n", "edge": "NORTH", "offset": 3, "width": 1 },
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ]
                }
                """.formatted(legend7);
        return TemplateLibrary.load(start, hall, cross, tee);
    }

    @Test
    void centerResultPreservesLayersAndFlags() {
        TemplateLibrary layered = layeredLibrary();
        TemplateStitchGenerator plain = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(layered).maxRooms(6)
                        .centerStart(true).balanceSpread(true).build());
        TemplateStitchGenerator centered = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(layered).maxRooms(6)
                        .centerStart(true).balanceSpread(true).centerResult(true).build());
        for (long seed = 1; seed <= 5; seed++) {
            Dungeon before = plain.generate(SQUARE, seed);
            Dungeon after = centered.generate(SQUARE, seed);
            assertSameTranslatedDungeon(before, after, "seed " + seed);
            assertTrue(countLayer(after.grid, TileLayer.OBSTACLE) > 0, "seed " + seed + " obstacles");
            assertTrue(countLayer(after.grid, TileLayer.CEILING) > 0, "seed " + seed + " ceilings");
            assertTrue(countFlags(after.grid) > 0, "seed " + seed + " flags");
            assertCentered(after, "seed " + seed);
        }
    }

    @Test
    void spreadKnobsStayDeterministic() {
        TemplateStitchGenerator generator = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).maxRooms(12)
                        .centerStart(true).balanceSpread(true).centerResult(true).build());
        for (long seed = 1; seed <= 5; seed++) {
            Dungeon first = generator.generate(SQUARE, seed);
            Dungeon second = generator.generate(SQUARE, seed);
            assertEquals(AsciiMap.render(first), AsciiMap.render(second), "seed " + seed);
            assertEquals(first.stairsUp, second.stairsUp, "seed " + seed);
            assertEquals(first.stairsDown, second.stairsDown, "seed " + seed);
            assertSameLayers(first.grid, second.grid, "seed " + seed);
        }
    }

    private static TemplateLibrary layeredLibrary() {
        String start = """
                {
                  "id": "lay_start",
                  "width": 7,
                  "height": 5,
                  "roles": ["start"],
                  "legend": {
                    "#": { "floor": "WALL" },
                    ".": { "floor": "ROOM_FLOOR" },
                    "D": { "floor": "DOOR" }
                  },
                  "rows": ["#######", "#.....#", "D.....D", "#.....#", "#######"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ]
                }
                """;
        String room = """
                {
                  "id": "lay_room",
                  "width": 7,
                  "height": 5,
                  "roles": ["normal"],
                  "legend": {
                    "#": { "floor": "WALL" },
                    ".": { "floor": "ROOM_FLOOR" },
                    "D": { "floor": "DOOR" },
                    "O": { "floor": "ROOM_FLOOR", "obstacle": "WALL" },
                    "c": { "floor": "ROOM_FLOOR", "ceiling": "WALL", "flags": ["OPEN_CEILING"] },
                    "s": { "floor": "ROOM_FLOOR", "flags": ["NO_SPAWN"] }
                  },
                  "rows": ["#######", "#O.c.s#", "D.....D", "#s.c.O#", "#######"],
                  "connectors": [
                    { "id": "w", "edge": "WEST", "offset": 2, "width": 1 },
                    { "id": "e", "edge": "EAST", "offset": 2, "width": 1 }
                  ],
                  "subroomSlots": [
                    { "id": "nook_slot", "x": 2, "y": 1, "width": 3, "height": 1, "role": "nook", "optional": true }
                  ]
                }
                """;
        String nook = """
                {
                  "id": "lay_nook",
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

    @Test
    void loopDoorChanceDefaultsOffAndMatchesExplicitZero() {
        TemplateStitchConfig defaults = TemplateStitchConfig.builder(library()).maxRooms(6).build();
        assertEquals(0.0, defaults.loopDoorChance);
        TemplateStitchGenerator plain = new TemplateStitchGenerator(defaults);
        TemplateStitchGenerator explicitZero = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).maxRooms(6).loopDoorChance(0.0).build());
        for (long seed = 1; seed <= 5; seed++) {
            Dungeon first = plain.generate(SQUARE, seed);
            Dungeon second = explicitZero.generate(SQUARE, seed);
            assertEquals(AsciiMap.render(first), AsciiMap.render(second), "seed " + seed);
            assertSameLayers(first.grid, second.grid, "seed " + seed);
        }
    }

    @Test
    void loopDoorChanceRangeValidated() {
        assertThrows(IllegalArgumentException.class, () -> new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).loopDoorChance(1.5).build()));
        assertThrows(IllegalArgumentException.class, () -> new TemplateStitchGenerator(
                TemplateStitchConfig.builder(library()).loopDoorChance(-0.1).build()));
    }

    @Test
    void loopDoorsConvertSharedWallsDeterministically() {
        TemplateLibrary spread = spreadLibrary();
        TemplateStitchGenerator none = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(spread).maxRooms(12).build());
        TemplateStitchGenerator doors = new TemplateStitchGenerator(
                TemplateStitchConfig.builder(spread).maxRooms(12).loopDoorChance(1.0).build());
        boolean sawConversion = false;
        for (long seed = 1; seed <= 20; seed++) {
            String where = "seed " + seed;
            Dungeon baseline = none.generate(SQUARE, seed);
            Dungeon looped = doors.generate(SQUARE, seed);
            Dungeon replay = doors.generate(SQUARE, seed);
            assertEquals(AsciiMap.render(looped), AsciiMap.render(replay), where + " replay");
            assertEquals(baseline.rooms.size(), looped.rooms.size(), where + " rooms");
            int conversions = 0;
            for (int i = 0; i < baseline.grid.width * baseline.grid.height; i++) {
                assertEquals(baseline.grid.getFlags(i), looped.grid.getFlags(i), where + " flags " + i);
                assertEquals(baseline.grid.getLayer(TileLayer.OBSTACLE, i),
                        looped.grid.getLayer(TileLayer.OBSTACLE, i), where + " obstacle " + i);
                assertEquals(baseline.grid.getLayer(TileLayer.CEILING, i),
                        looped.grid.getLayer(TileLayer.CEILING, i), where + " ceiling " + i);
                Tile before = normalizeStairs(baseline.grid.get(i));
                Tile after = normalizeStairs(looped.grid.get(i));
                if (before == after) {
                    continue;
                }
                conversions++;
                assertEquals(Tile.WALL, before, where + " converted origin " + i);
                assertEquals(Tile.DOOR, after, where + " converted target " + i);
                assertFalse(looped.grid.hasFlag(i, TileGrid.FLAG_PROTECTED), where + " protected " + i);
            }
            for (int a = 0; a < baseline.rooms.size(); a++) {
                for (int b = a + 1; b < baseline.rooms.size(); b++) {
                    if (baseline.graph.adjacent(a, b)) {
                        assertTrue(looped.graph.adjacent(a, b), where + " edge " + a + "-" + b);
                    }
                }
            }
            if (baseline.graph.allReachable()) {
                assertTrue(looped.graph.allReachable(), where);
            }
            sawConversion |= conversions > 0;
        }
        assertTrue(sawConversion, "no loop door converted in 20 seeds");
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

    private static int[] boundingBox(Dungeon dungeon) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (Room room : dungeon.rooms) {
            minX = Math.min(minX, room.x);
            minY = Math.min(minY, room.y);
            maxX = Math.max(maxX, room.x + room.width);
            maxY = Math.max(maxY, room.y + room.height);
        }
        return new int[] {minX, minY, maxX, maxY};
    }

    private static double aspectOf(int[] box) {
        int spanX = Math.max(1, box[2] - box[0]);
        int spanY = Math.max(1, box[3] - box[1]);
        return (double) Math.max(spanX, spanY) / Math.min(spanX, spanY);
    }

    private static void assertCentered(Dungeon dungeon, String where) {
        int[] box = boundingBox(dungeon);
        assertTrue(Math.abs(box[0] + box[2] - dungeon.grid.width) <= 4,
                where + " x centre off: " + box[0] + ".." + box[2]);
        assertTrue(Math.abs(box[1] + box[3] - dungeon.grid.height) <= 4,
                where + " y centre off: " + box[1] + ".." + box[3]);
    }

    private static int countLayer(TileGrid grid, TileLayer layer) {
        int count = 0;
        for (int i = 0; i < grid.width * grid.height; i++) {
            if (grid.getLayer(layer, i) != TileGrid.EMPTY_LAYER) {
                count++;
            }
        }
        return count;
    }

    private static int countFlags(TileGrid grid) {
        int count = 0;
        for (int i = 0; i < grid.width * grid.height; i++) {
            if (grid.getFlags(i) != 0) {
                count++;
            }
        }
        return count;
    }

    private static void assertSameTranslatedDungeon(Dungeon plain, Dungeon centered, String where) {
        int[] before = boundingBox(plain);
        int[] after = boundingBox(centered);
        int dx = after[0] - before[0];
        int dy = after[1] - before[1];
        assertEquals(before[2] - before[0], after[2] - after[0], where + " span x");
        assertEquals(before[3] - before[1], after[3] - after[1], where + " span y");
        for (int y = 0; y < centered.grid.height; y++) {
            for (int x = 0; x < centered.grid.width; x++) {
                int bx = x - dx;
                int by = y - dy;
                int to = centered.grid.index(x, y);
                if (!plain.grid.inBounds(bx, by)) {
                    assertEquals(Tile.ROCK, centered.grid.get(to), where + " fringe floor " + x + "," + y);
                    assertEquals(TileGrid.EMPTY_LAYER, centered.grid.getLayer(TileLayer.OBSTACLE, to), where);
                    assertEquals(TileGrid.EMPTY_LAYER, centered.grid.getLayer(TileLayer.CEILING, to), where);
                    assertEquals(0, centered.grid.getFlags(to), where);
                    continue;
                }
                int from = plain.grid.index(bx, by);
                assertEquals(normalizeStairs(plain.grid.get(from)), normalizeStairs(centered.grid.get(to)),
                        where + " floor " + x + "," + y);
                assertEquals(plain.grid.getLayer(TileLayer.OBSTACLE, from),
                        centered.grid.getLayer(TileLayer.OBSTACLE, to), where + " obstacle " + x + "," + y);
                assertEquals(plain.grid.getLayer(TileLayer.CEILING, from),
                        centered.grid.getLayer(TileLayer.CEILING, to), where + " ceiling " + x + "," + y);
                assertEquals(plain.grid.getFlags(from), centered.grid.getFlags(to),
                        where + " flags " + x + "," + y);
            }
        }
    }

    private static Tile normalizeStairs(Tile tile) {
        return tile == Tile.STAIRS_UP || tile == Tile.STAIRS_DOWN ? Tile.ROOM_FLOOR : tile;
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
