package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.TextColours;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Pure StatRow logic: valueState names from widgets.cpp and the
 * selected-name colour pick. Actor construction stays out of
 * headless tests (it needs a Skin with fonts); the statics carry
 * the ported rules.
 */
class StatRowTest {

    @Test
    void increasedWhenModifiedAboveBase() {
        // widgets.cpp:62-63 / :153-154
        assertEquals("increased", StatRow.valueState(11, 10));
        assertEquals("increased", StatRow.valueState(10.5f, 10f));
    }

    @Test
    void decreasedWhenModifiedBelowBase() {
        // widgets.cpp:64-65 / :155-156
        assertEquals("decreased", StatRow.valueState(9, 10));
        assertEquals("decreased", StatRow.valueState(9.5f, 10f));
    }

    @Test
    void normalWhenModifiedEqualsBase() {
        // widgets.cpp:66-67 / :157-158
        assertEquals("normal", StatRow.valueState(10, 10));
        assertEquals("normal", StatRow.valueState(0, 0));
    }

    @Test
    void selectedNameTakesLinkColour() {
        // widgets.cpp:74 / :165
        TextColours colours = colours();
        assertSame(colours.link, StatRow.nameColour(true, colours));
    }

    @Test
    void unselectedNameTakesNormalColour() {
        // widgets.cpp:74 / :165
        TextColours colours = colours();
        assertSame(colours.normal, StatRow.nameColour(false, colours));
    }

    @Test
    void nullColoursFallBackToDefault() {
        assertSame(TextColours.DEFAULT, StatRow.nameColour(true, null));
        assertSame(TextColours.DEFAULT, StatRow.nameColour(false, null));
    }

    private static TextColours colours() {
        Map<String, String> tags = new HashMap<>();
        tags.put("link", "1 0 0");
        tags.put("normal", "0 1 0");
        return TextColours.loadColours(tags);
    }
}
