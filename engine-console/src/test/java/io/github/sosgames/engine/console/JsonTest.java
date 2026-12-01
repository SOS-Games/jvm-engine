package io.github.sosgames.engine.console;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonTest {
    @Test
    void roundTripsStringsNumbersAndEscapes() {
        Json.Obj obj = Json.obj()
                .put("ok", true)
                .put("n", 2)
                .put("text", "a\"b\\c\n\u0001")
                .put("items", Json.arr().add("x").add(false).add(Json.nul()));
        Json.Obj parsed = (Json.Obj) Json.parse(obj.toString());
        assertTrue(parsed.bool("ok"));
        assertEquals(2L, parsed.lng("n"));
        assertEquals("a\"b\\c\n\u0001", parsed.str("text"));
        Json.Arr items = parsed.arr("items");
        assertEquals(3, items.size());
        assertEquals("x", ((Json.Str) items.get(0)).value());
        assertEquals(false, ((Json.Bool) items.get(1)).value());
        assertTrue(items.get(2) instanceof Json.Null);
    }

    @Test
    void rejectsTrailingJunkAndNonFiniteNumbers() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":1} trailing"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":01}"));
        assertThrows(IllegalArgumentException.class, () -> Json.obj().put("x", Double.NaN));
    }
}
