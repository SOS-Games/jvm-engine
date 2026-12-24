package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Synthetic cursor.xml exercising every cursor.cpp:29-36 Property key plus malformed input. */
class CursorSpecTest {

    private static final String XML = """
            <Resource name="default" type="ResourceImageSetPointer">
              <Property key="Point" value="3 2"/>
              <Property key="Size" value="24 24"/>
              <Property key="Resource" value="cursor_default"/>
            </Resource>
            <Resource name="grab" type="ResourceImageSetPointer">
              <Property value="5,6" key="Point"/>
              <Property key="Rotation" value="90"/>
              <Property key="Bogus" value="ignored"/>
              <Property key="Size" value="not ints"/>
            </Resource>
            <Property key="Point" value="9 9"/>
            <Resource name="minimal"/>
            """;

    @Test
    void parsesPointSizeAndResource() {
        List<CursorSpec.Entry> entries = CursorSpec.parse(XML);
        assertEquals(3, entries.size());
        CursorSpec.Entry entry = entries.get(0);
        assertEquals("default", entry.name());
        assertEquals(3, entry.pointX());
        assertEquals(2, entry.pointY());
        assertEquals(24, entry.sizeW());
        assertEquals(24, entry.sizeH());
        assertEquals(0, entry.rotation());
        assertEquals("cursor_default", entry.resource());
    }

    @Test
    void parsesSwappedAttributesCommaPointAndRotation() {
        CursorSpec.Entry entry = CursorSpec.parse(XML).get(1);
        assertEquals("grab", entry.name());
        // value="5,6" with key after value: comma split gives (5,6); stray Property after </Resource> must not overwrite.
        assertEquals(5, entry.pointX());
        assertEquals(6, entry.pointY());
        assertEquals(90, entry.rotation());
        // "not ints" components fail to parse and stay 0; no Resource property leaves null.
        assertEquals(0, entry.sizeW());
        assertEquals(0, entry.sizeH());
        assertNull(entry.resource());
    }

    @Test
    void bareResourceKeepsDefaults() {
        CursorSpec.Entry entry = CursorSpec.parse(XML).get(2);
        assertEquals("minimal", entry.name());
        assertEquals(0, entry.pointX());
        assertEquals(0, entry.pointY());
        assertEquals(0, entry.sizeW());
        assertEquals(0, entry.sizeH());
        assertEquals(0, entry.rotation());
        assertNull(entry.resource());
    }

    @Test
    void hotspotOffsetSubtractsPoint() {
        // cursor.cpp:53 setPosition: (mouseX - pointX, mouseY - pointY, sizeW, sizeH).
        // (100-3, 50-2, 24, 24) = (97, 48, 24, 24).
        CursorSpec.Entry entry = CursorSpec.parse(XML).get(0);
        int[] rect = CursorSpec.offsetFor(entry, 100, 50);
        assertEquals(97, rect[0]);
        assertEquals(48, rect[1]);
        assertEquals(24, rect[2]);
        assertEquals(24, rect[3]);
    }

    @Test
    void nullAndEmptyParseToNoEntries() {
        assertTrue(CursorSpec.parse(null).isEmpty());
        assertTrue(CursorSpec.parse("").isEmpty());
        assertTrue(CursorSpec.parse("no tags here").isEmpty());
    }
}
