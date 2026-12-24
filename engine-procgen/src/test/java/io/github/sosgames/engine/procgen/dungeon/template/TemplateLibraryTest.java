package io.github.sosgames.engine.procgen.dungeon.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sosgames.engine.procgen.dungeon.common.Facing;
import io.github.sosgames.engine.procgen.dungeon.common.Tile;
import io.github.sosgames.engine.procgen.dungeon.common.TileGrid;

import java.util.List;

import org.junit.jupiter.api.Test;

class TemplateLibraryTest {
    private static final String BASE = """
            {
              "id": "t_base",
              "width": 5,
              "height": 3,
              "roles": ["normal"],
              "allowRotate": true,
              "allowMirror": true,
              "legend": {
                "#": { "floor": "WALL" },
                ".": { "floor": "ROOM_FLOOR" },
                "D": { "floor": "DOOR" },
                "O": { "floor": "ROOM_FLOOR", "obstacle": "WALL" }
              },
              "rows": ["#D###", "#.O.#", "##D##"],
              "obstacleRows": ["#####", "#OOO#", "#####"],
              "connectors": [
                { "id": "n", "edge": "NORTH", "offset": 1, "width": 2 },
                { "id": "e", "edge": "EAST", "offset": 0, "width": 1 }
              ],
              "subroomSlots": [
                { "id": "slot", "x": 1, "y": 1, "width": 2, "height": 1, "role": "nook", "optional": true }
              ]
            }
            """;

    @Test
    void parsesTheSpecExampleFromClasspath() {
        TemplateLibrary library = TemplateLibrary.loadClasspath("templates/synthetic_hall_cross_01.json");
        RoomTemplate template = library.get("synthetic_hall_cross_01").orElseThrow();
        assertEquals(9, template.width);
        assertEquals(7, template.height);
        assertEquals(List.of("normal", "junction"), template.roles);
        assertEquals(2.0, template.weight);
        assertTrue(template.allowRotate);
        assertFalse(template.allowMirror);
        assertEquals(Tile.WATER, template.legend.get('~').floor());
        assertEquals(TileGrid.FLAG_NO_SPAWN | TileGrid.FLAG_NO_HAZARD, template.legend.get('~').flags());
        assertEquals(Byte.valueOf(TileGrid.EMPTY_LAYER), template.legend.get('O').ceiling());
        assertEquals(TileGrid.FLAG_OPEN_CEILING | TileGrid.FLAG_NO_HAZARD, template.legend.get('O').flags());
        assertEquals(4, template.connectors.size());
        assertEquals(Facing.N, template.connectors.get(0).edge);
        assertEquals(1, template.subroomSlots.size());
        SubroomSlot slot = template.subroomSlots.get(0);
        assertEquals("center_nook", slot.id);
        assertEquals("nook", slot.role);
        assertTrue(slot.optional);
    }

    @Test
    void librarySortsByIdAndIndexesRoles() {
        TemplateLibrary library = TemplateLibrary.load(
                templateJson("zeta", "[\"normal\"]"),
                templateJson("alpha", "[\"start\"]"),
                templateJson("mid", "[\"normal\", \"exit\"]"));
        assertEquals(List.of("alpha", "mid", "zeta"),
                library.templates().stream().map(t -> t.id).toList());
        assertEquals(List.of("alpha"), library.byRole("start").stream().map(t -> t.id).toList());
        assertEquals(List.of("mid", "zeta"), library.byRole("normal").stream().map(t -> t.id).toList());
        assertTrue(library.get("missing").isEmpty());
    }

    @Test
    void duplicateIdsFail() {
        String one = templateJson("dup", "[\"normal\"]");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TemplateLibrary.load(one, one));
        assertTrue(ex.getMessage().contains("dup"), ex.getMessage());
    }

    @Test
    void invalidTemplatesFailNamingTheTemplate() {
        assertBad(BASE.replace("\"#D###\"", "\"#D##\""), "t_base"); // short row
        assertBad(BASE.replace("\"#.O.#\"", "\"#.X.#\""), "t_base"); // char not in legend
        assertBad(BASE.replace("\"offset\": 1", "\"offset\": 4"), "t_base"); // connector span off edge
        assertBad(BASE.replace("\"x\": 1, \"y\": 1, \"width\": 2", "\"x\": 4, \"y\": 1, \"width\": 2"), "t_base");
        assertBad(BASE.replace("\"obstacle\": \"WALL\"", "\"obstacle\": \"WALL\", \"flags\": [\"BOGUS\"]")
                .replace("\"#\": { \"floor\": \"WALL\" }", "\"#\": { \"floor\": \"WALL\" }"), "t_base");
        assertBad(BASE.replace("\"width\": 5", "\"width\": \"five\""), "t_base");
        assertBad(BASE.replace("\"roles\": [\"normal\"]", "\"roles\": []"), "t_base");
    }

    @Test
    void overlappingSlotsFail() {
        String bad = BASE.replace(
                "{ \"id\": \"slot\", \"x\": 1, \"y\": 1, \"width\": 2, \"height\": 1, \"role\": \"nook\", \"optional\": true }",
                "{ \"id\": \"a\", \"x\": 1, \"y\": 1, \"width\": 2, \"height\": 1, \"role\": \"nook\", \"optional\": true },"
                        + " { \"id\": \"b\", \"x\": 2, \"y\": 1, \"width\": 2, \"height\": 1, \"role\": \"nook\", \"optional\": true }");
        assertBad(bad, "t_base");
    }

    @Test
    void malformedJsonFails() {
        assertThrows(IllegalArgumentException.class, () -> TemplateLibrary.parseTemplate("{ not json"));
        assertThrows(IllegalArgumentException.class, () -> TemplateLibrary.parseTemplate(BASE + " trailing"));
        assertThrows(IllegalArgumentException.class,
                () -> TemplateLibrary.parseTemplate(BASE.replace("\"height\": 3", "\"height\": 3, \"height\": 3")));
    }

    @Test
    void fourQuarterTurnsReturnTheOriginal() {
        RoomTemplate original = TemplateLibrary.parseTemplate(BASE);
        RoomTemplate spun = original;
        for (int i = 0; i < 4; i++) {
            spun = TemplateTransform.rotate90(spun);
        }
        assertEquals(original.width, spun.width);
        assertEquals(original.height, spun.height);
        assertEquals(original.rows, spun.rows);
        assertEquals(original.obstacleRows, spun.obstacleRows);
        assertEquals(original.connectors.size(), spun.connectors.size());
        for (int i = 0; i < original.connectors.size(); i++) {
            TemplateConnector a = original.connectors.get(i);
            TemplateConnector b = spun.connectors.get(i);
            assertEquals(a.edge, b.edge);
            assertEquals(a.offset, b.offset);
            assertEquals(a.width, b.width);
        }
        assertEquals(1, spun.subroomSlots.size());
        SubroomSlot a = original.subroomSlots.get(0);
        SubroomSlot b = spun.subroomSlots.get(0);
        assertEquals(a.x, b.x);
        assertEquals(a.y, b.y);
        assertEquals(a.width, b.width);
        assertEquals(a.height, b.height);
    }

    @Test
    void quarterTurnMovesEdgesOffsetsAndSlots() {
        RoomTemplate original = TemplateLibrary.parseTemplate(BASE);
        RoomTemplate rotated = TemplateTransform.rotate90(original);
        assertEquals(3, rotated.width);
        assertEquals(5, rotated.height);
        assertEquals(List.of("###", "#.D", "DO#", "#.#", "###"), rotated.rows);
        TemplateConnector north = rotated.connectors.get(0);
        assertEquals(Facing.E, north.edge);
        assertEquals(1, north.offset);
        assertEquals(2, north.width);
        TemplateConnector east = rotated.connectors.get(1);
        assertEquals(Facing.S, east.edge);
        assertEquals(2, east.offset); // old height 3 - width 1 - offset 0
        SubroomSlot slot = rotated.subroomSlots.get(0);
        assertEquals(1, slot.x);
        assertEquals(1, slot.y);
        assertEquals(1, slot.width);
        assertEquals(2, slot.height);
    }

    @Test
    void mirrorsMoveEdgesOffsetsAndSlots() {
        RoomTemplate original = TemplateLibrary.parseTemplate(BASE);

        RoomTemplate flipH = TemplateTransform.mirrorHorizontal(original);
        assertEquals(List.of("###D#", "#.O.#", "##D##"), flipH.rows);
        assertEquals(Facing.N, flipH.connectors.get(0).edge);
        assertEquals(2, flipH.connectors.get(0).offset); // width 5 - span 2 - offset 1
        assertEquals(Facing.W, flipH.connectors.get(1).edge);
        assertEquals(0, flipH.connectors.get(1).offset);
        assertEquals(2, flipH.subroomSlots.get(0).x); // 5 - 1 - 2

        RoomTemplate flipV = TemplateTransform.mirrorVertical(original);
        assertEquals(List.of("##D##", "#.O.#", "#D###"), flipV.rows);
        assertEquals(Facing.S, flipV.connectors.get(0).edge);
        assertEquals(1, flipV.connectors.get(0).offset);
        assertEquals(Facing.E, flipV.connectors.get(1).edge);
        assertEquals(2, flipV.connectors.get(1).offset); // height 3 - width 1 - offset 0
        assertEquals(1, flipV.subroomSlots.get(0).y); // 3 - 1 - 1
    }

    @Test
    void mirrorTwiceReturnsTheOriginal() {
        RoomTemplate original = TemplateLibrary.parseTemplate(BASE);
        assertEquals(original.rows,
                TemplateTransform.mirrorHorizontal(TemplateTransform.mirrorHorizontal(original)).rows);
        assertEquals(original.rows,
                TemplateTransform.mirrorVertical(TemplateTransform.mirrorVertical(original)).rows);
        RoomTemplate viaTransform = TemplateTransform.transform(original, 4, false, false);
        assertEquals(original.rows, viaTransform.rows);
        assertEquals(original.connectors.get(0).offset, viaTransform.connectors.get(0).offset);
    }

    private static String templateJson(String id, String roles) {
        return """
                {
                  "id": "%s",
                  "width": 3,
                  "height": 3,
                  "roles": %s,
                  "legend": {
                    "#": { "floor": "WALL" },
                    ".": { "floor": "ROOM_FLOOR" },
                    "D": { "floor": "DOOR" }
                  },
                  "rows": ["###", "#D#", "###"],
                  "connectors": [{ "edge": "SOUTH", "offset": 1, "width": 1 }]
                }
                """.formatted(id, roles);
    }

    private static void assertBad(String json, String id) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> TemplateLibrary.parseTemplate(json));
        assertTrue(ex.getMessage().contains(id), ex.getMessage());
    }
}
