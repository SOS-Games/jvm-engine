package io.github.sosgames.engine.threed;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VertexLayoutTest {

    @Test
    void positionNormalUvColorIsTwelveFloats() {
        VertexLayout layout = VertexLayout.POSITION_NORMAL_UV_COLOR;
        assertEquals(12, layout.strideFloats());
        assertEquals(0, layout.offsetOf("position"));
        assertEquals(3, layout.offsetOf("normal"));
        assertEquals(6, layout.offsetOf("uv"));
        assertEquals(8, layout.offsetOf("color"));
        assertEquals(3, layout.componentsOf("position"));
        assertEquals(4, layout.componentsOf("color"));
    }

    @Test
    void strideSumsComponentsInOrder() {
        VertexLayout layout = new VertexLayout(List.of(
            new VertexLayout.Attribute("position", 3),
            new VertexLayout.Attribute("color", 4)));
        assertEquals(7, layout.strideFloats());
        assertEquals(3, layout.offsetOf("color"));
    }

    @Test
    void unknownAttributeThrows() {
        assertThrows(IllegalArgumentException.class,
            () -> VertexLayout.POSITION_NORMAL_UV_COLOR.offsetOf("tangent"));
        assertThrows(IllegalArgumentException.class,
            () -> VertexLayout.POSITION_NORMAL_UV_COLOR.componentsOf("tangent"));
    }

    @Test
    void emptyAndZeroComponentLayoutsThrow() {
        assertThrows(IllegalArgumentException.class, () -> new VertexLayout(List.of()));
        assertThrows(IllegalArgumentException.class,
            () -> new VertexLayout(List.of(new VertexLayout.Attribute("position", 0))));
    }
}
