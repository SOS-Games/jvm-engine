package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextColoursTest {
    private static final float EPS = 0.000001f;

    @Test
    void hexSixParsesBytesOver255() {
        // #FF8000: r=255/255=1, g=128/255=0.5019608, b=0/255=0, alpha=1.
        TextColours.Colour colour = TextColours.Colour.parse("#FF8000");
        assertEquals(1f, colour.red(), EPS);
        assertEquals(0.5019608f, colour.green(), EPS);
        assertEquals(0f, colour.blue(), EPS);
        assertEquals(1f, colour.alpha(), EPS);
    }

    @Test
    void hexEightParsesAlphaLast() {
        // #00000080: alpha byte 0x80=128 -> 128/255=0.5019608.
        TextColours.Colour colour = TextColours.Colour.parse("#00000080");
        assertEquals(0f, colour.red(), EPS);
        assertEquals(0.5019608f, colour.alpha(), EPS);
    }

    @Test
    void spaceSeparatedFloatsParse() {
        // "0.25 0.5 0.75": exact binary fractions, alpha defaults to 1.
        TextColours.Colour rgb = TextColours.Colour.parse("0.25 0.5 0.75");
        assertEquals(0.25f, rgb.red(), EPS);
        assertEquals(0.5f, rgb.green(), EPS);
        assertEquals(0.75f, rgb.blue(), EPS);
        assertEquals(1f, rgb.alpha(), EPS);
        // Four components carry alpha verbatim.
        TextColours.Colour rgba = TextColours.Colour.parse("1 0 0 0.5");
        assertEquals(1f, rgba.red(), EPS);
        assertEquals(0.5f, rgba.alpha(), EPS);
    }

    @Test
    void missingOrMalformedFallsBackToDefaultWhite() {
        // MyGUI Colour default is (1,1,1,1); every unusable input lands there.
        assertWhite(TextColours.Colour.parse(null));
        assertWhite(TextColours.Colour.parse(""));
        assertWhite(TextColours.Colour.parse("   "));
        assertWhite(TextColours.Colour.parse("#GGGGGG"));
        assertWhite(TextColours.Colour.parse("#FF00"));
        assertWhite(TextColours.Colour.parse("1 2"));
        assertWhite(TextColours.Colour.parse("a b c"));
    }

    @Test
    void loadColoursFillsAllFifteenWithMissingFallback() {
        Map<String, String> values = new HashMap<>();
        values.put("header", "#FF0000");
        values.put("normal", "0 1 0");
        values.put("journal_link_over", "0 0 1 0.5");
        TextColours colours = TextColours.loadColours(values);
        // header #FF0000 -> (1,0,0,1); normal "0 1 0" -> (0,1,0,1).
        assertEquals(1f, colours.header.red(), EPS);
        assertEquals(0f, colours.header.green(), EPS);
        assertEquals(1f, colours.normal.green(), EPS);
        assertEquals(0.5f, colours.journalLinkOver.alpha(), EPS);
        // Untouched fields (notify, link, answer, journalTopic, ...) keep the default.
        assertWhite(colours.notify);
        assertWhite(colours.link);
        assertWhite(colours.linkPressed);
        assertWhite(colours.answerPressed);
        assertWhite(colours.journalTopicPressed);
        // Missing map entirely: all fifteen default.
        TextColours empty = TextColours.loadColours(null);
        assertWhite(empty.header);
        assertWhite(empty.journalLink);
    }

    @Test
    void getTextColourResolvesByTypeName() {
        // Tag types use underscores in OpenMW (link_over etc., textcolours.cpp:20-34).
        Map<String, String> values = Map.of("link_over", "#0000FF");
        assertEquals(1f, TextColours.getTextColour(values, "link_over").blue(), EPS);
        assertWhite(TextColours.getTextColour(values, "link"));
        assertWhite(TextColours.getTextColour(null, "link_over"));
    }

    private static void assertWhite(TextColours.Colour colour) {
        assertEquals(1f, colour.red(), EPS);
        assertEquals(1f, colour.green(), EPS);
        assertEquals(1f, colour.blue(), EPS);
        assertEquals(1f, colour.alpha(), EPS);
    }
}
