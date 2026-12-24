package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** ConsoleText completion prefix rules and find next/previous wrap. */
class ConsoleTextTest {
    private static final List<String> NAMES =
        List.of("additem", "position", "positioncell", "print", "setcell");

    // console.cpp:636-779 @ f4bec41 (complete). Empty fragment lists
    // every name with the input unchanged (:703-707).
    @Test
    void completeEmptyListsAll() {
        ConsoleText.Completion empty = ConsoleText.complete("", NAMES);
        assertEquals("", empty.output());
        assertEquals(NAMES, empty.matches());
        ConsoleText.Completion leadingSpace = ConsoleText.complete(" pos", NAMES);
        assertEquals(" pos", leadingSpace.output());
        assertEquals(NAMES, leadingSpace.matches());
    }

    // Common-prefix extension (:761-778): "position" is the whole
    // shorter match, so completion lands exactly on it.
    @Test
    void completeCommonPrefix() {
        ConsoleText.Completion pos = ConsoleText.complete("pos", NAMES);
        assertEquals("position", pos.output());
        assertEquals(List.of("position", "positioncell"), pos.matches());
        assertEquals("position", ConsoleText.complete("POS", NAMES).output());
        assertEquals("set position", ConsoleText.complete("set pos", NAMES).output());
    }

    // Single match terminates with a space (:742-759).
    @Test
    void completeSingleMatch() {
        assertEquals("print ", ConsoleText.complete("prin", NAMES).output());
        assertEquals("zzz", ConsoleText.complete("zzz", NAMES).output());
        assertEquals(List.of(), ConsoleText.complete("zzz", NAMES).matches());
    }

    // Explicit reference is stripped for matching but kept (:644-649).
    @Test
    void completeExplicitRef() {
        assertEquals("player->position", ConsoleText.complete("player->pos", NAMES).output());
        assertEquals("player->print ", ConsoleText.complete("player->prin", NAMES).output());
    }

    // Quote handling (:651-679): unterminated quote completes inside
    // the quote and closes it on a single match; a terminated quote
    // with a trailing word completes that word.
    @Test
    void completeQuotes() {
        assertEquals("\"print\" ", ConsoleText.complete("\"prin", NAMES).output());
        assertEquals("\"position", ConsoleText.complete("\"pos", NAMES).output());
        assertEquals("\"foo bar\" position",
            ConsoleText.complete("\"foo bar\" pos", NAMES).output());
        ConsoleText.Completion closed = ConsoleText.complete("\"position\"", NAMES);
        assertEquals("\"position\"", closed.output());
        assertEquals(NAMES, closed.matches());
    }

    // A single match containing a space gains quotes (:745-750). The
    // completion tail is the text after the last space (:682-696),
    // matched as a name prefix (:719-726): "set le" therefore cannot
    // match "set level" and stays unchanged, as in OpenMW.
    @Test
    void completeNameWithSpace() {
        assertEquals("\"set level\" ", ConsoleText.complete("set", List.of("set level")).output());
        assertEquals("set le", ConsoleText.complete("set le", List.of("set level", "setcell")).output());
    }

    // console.cpp:469-602 @ f4bec41 (find): next walks forward and
    // wraps to the other half; previous mirrors it.
    @Test
    void findStringNextPreviousWrap() {
        String history = "foo bar foo baz FOO";
        ConsoleText.Finder finder = new ConsoleText.Finder();
        finder.setSearchTerm("foo", true, false);
        assertArrayEquals(new int[] {0, 3}, finder.findNext(history));
        assertArrayEquals(new int[] {8, 3}, finder.findNext(history));
        // Forward past the end wraps to the first half (:501-505).
        assertArrayEquals(new int[] {0, 3}, finder.findNext(history));
        assertArrayEquals(new int[] {8, 3}, finder.findNext(history));
        // Previous from 8 finds 0, then wraps to the last hit (:506-510).
        assertArrayEquals(new int[] {0, 3}, finder.findPrevious(history));
        assertArrayEquals(new int[] {8, 3}, finder.findPrevious(history));
        // Empty term: findOccurrence returns without searching (:471-474).
        assertArrayEquals(new int[] {-1, 0}, new ConsoleText.Finder().findNext(history));
    }

    @Test
    void findCaseInsensitiveAndRegex() {
        String history = "foo bar foo baz FOO";
        ConsoleText.Finder insensitive = new ConsoleText.Finder();
        insensitive.setSearchTerm("FOO", false, false);
        assertArrayEquals(new int[] {0, 3}, insensitive.findNext(history));
        assertArrayEquals(new int[] {8, 3}, insensitive.findNext(history));
        assertArrayEquals(new int[] {16, 3}, insensitive.findNext(history));

        ConsoleText.Finder regex = new ConsoleText.Finder();
        regex.setSearchTerm("f.o", true, true);
        assertArrayEquals(new int[] {0, 3}, regex.findNext(history));
        assertArrayEquals(new int[] {8, 3}, regex.findNext(history));
        // Case-sensitive: FOO does not match; wrap returns to 0.
        assertArrayEquals(new int[] {0, 3}, regex.findNext(history));

        ConsoleText.Finder reverse = new ConsoleText.Finder();
        reverse.setSearchTerm("FOO", false, true);
        // First previous search takes the last match in range (:553-562).
        assertArrayEquals(new int[] {16, 3}, reverse.findPrevious(history));
    }

    @Test
    void findMissesAndTermReset() {
        String history = "foo bar foo baz";
        ConsoleText.Finder finder = new ConsoleText.Finder();
        finder.setSearchTerm("quux", true, false);
        assertArrayEquals(new int[] {-1, 0}, finder.findNext(history));
        finder.setSearchTerm("[", true, true);
        assertArrayEquals(new int[] {-1, 0}, finder.findNext(history));

        finder.setSearchTerm("foo", true, false);
        assertArrayEquals(new int[] {0, 3}, finder.findNext(history));
        // console.cpp:443-448: an unchanged term keeps the position.
        finder.setSearchTerm("foo", true, false);
        assertArrayEquals(new int[] {8, 3}, finder.findNext(history));
        // A changed term resets to the start.
        finder.setSearchTerm("bar", true, false);
        assertArrayEquals(new int[] {4, 3}, finder.findNext(history));
    }
}
