package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.sosgames.engine.ui.KeyboardNavigation.Direction.DOWN;
import static io.github.sosgames.engine.ui.KeyboardNavigation.Direction.LEFT;
import static io.github.sosgames.engine.ui.KeyboardNavigation.Direction.NEXT;
import static io.github.sosgames.engine.ui.KeyboardNavigation.Direction.PREV;
import static io.github.sosgames.engine.ui.KeyboardNavigation.Direction.RIGHT;
import static io.github.sosgames.engine.ui.KeyboardNavigation.Direction.UP;
import static io.github.sosgames.engine.ui.KeyboardNavigation.switchFocus;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pure rect-list switchFocus cases from keyboardnavigation.cpp
 * semantics: the candidate is the list neighbour (index +/- 1,
 * clamped or wrapped), then the dominance test decides. Tops grow
 * downward, as in MyGUI.
 */
class KeyboardNavigationTest {
    private static final int NONE = -1;

    private static KeyboardNavigation.RectEntry rect(float left, float top) {
        return new KeyboardNavigation.RectEntry(left, top, 10f, 10f, true, false);
    }

    private static KeyboardNavigation.RectEntry textRect(float left, float top) {
        return new KeyboardNavigation.RectEntry(left, top, 10f, 10f, false, false);
    }

    private static KeyboardNavigation.RectEntry tabbable(float left, float top) {
        return new KeyboardNavigation.RectEntry(left, top, 10f, 10f, true, true);
    }

    @Test
    void downMovesToVerticalNeighbour() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(0, 24), rect(0, 48));
        assertEquals(1, switchFocus(w, 0, DOWN, false));
        assertEquals(2, switchFocus(w, 1, DOWN, false));
    }

    @Test
    void upMovesToVerticalNeighbourAbove() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(0, 24));
        assertEquals(0, switchFocus(w, 1, UP, false));
    }

    @Test
    void downBlockedWhenNeighbourIsHorizontal() {
        // List neighbour sits right, not below: vertdiff 0, not vertical.
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 0));
        assertEquals(NONE, switchFocus(w, 0, DOWN, false));
    }

    @Test
    void downBlockedAtLastWithClamp() {
        // Candidate clamps to self: vertdiff 0 fails vertdiff > 0.
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(0, 24));
        assertEquals(NONE, switchFocus(w, 1, DOWN, false));
    }

    @Test
    void rightMovesToHorizontalNeighbour() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 0), rect(48, 0));
        assertEquals(1, switchFocus(w, 0, RIGHT, false));
    }

    @Test
    void rightBlockedWhenNeighbourIsVertical() {
        // Candidate is below: isVertical true rejects RIGHT.
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(0, 24));
        assertEquals(NONE, switchFocus(w, 0, RIGHT, false));
    }

    @Test
    void leftMovesBackAndBlocksAtFirst() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 0));
        assertEquals(0, switchFocus(w, 1, LEFT, false));
        assertEquals(NONE, switchFocus(w, 0, LEFT, false));
    }

    @Test
    void exactDiagonalTieIsNotVertical() {
        // abs(vert) == abs(horiz): isVertical false, so DOWN blocks
        // but RIGHT (horizdiff > 0) passes.
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 24));
        assertEquals(NONE, switchFocus(w, 0, DOWN, false));
        assertEquals(1, switchFocus(w, 0, RIGHT, false));
    }

    @Test
    void nextCyclesIgnoringDominance() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 0));
        assertEquals(1, switchFocus(w, 0, NEXT, true));
        assertEquals(0, switchFocus(w, 1, NEXT, true));
        assertEquals(1, switchFocus(w, 0, PREV, true));
    }

    @Test
    void nextAtLastClampsToSelfWithoutWrap() {
        // Clamped index is the current widget; cycle sets focus anyway.
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 0));
        assertEquals(1, switchFocus(w, 1, NEXT, false));
        assertEquals(0, switchFocus(w, 0, PREV, false));
    }

    @Test
    void cycleWithNoFocusSelectsFirst() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(24, 0));
        assertEquals(0, switchFocus(w, -1, NEXT, true));
        assertEquals(0, switchFocus(w, -1, PREV, true));
    }

    @Test
    void directionalWithNoFocusDoesNothing() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(0, 24));
        assertEquals(NONE, switchFocus(w, -1, DOWN, false));
        assertEquals(NONE, switchFocus(w, -1, RIGHT, false));
    }

    @Test
    void nonButtonFocusBlocksDirectionalButCycles() {
        List<KeyboardNavigation.RectEntry> w = List.of(textRect(0, 0), rect(0, 24));
        assertEquals(NONE, switchFocus(w, 0, DOWN, false));
        assertEquals(1, switchFocus(w, 0, NEXT, true));
    }

    @Test
    void acceptTabFocusRefusesCycle() {
        List<KeyboardNavigation.RectEntry> w = List.of(tabbable(0, 0), rect(0, 24));
        assertEquals(NONE, switchFocus(w, 0, NEXT, true));
        assertEquals(NONE, switchFocus(w, 0, PREV, true));
    }

    @Test
    void focusOutsideListFallsBackOnlyForCycle() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0), rect(0, 24));
        assertEquals(0, switchFocus(w, 7, NEXT, true));
        assertEquals(NONE, switchFocus(w, 7, DOWN, false));
    }

    @Test
    void emptyListNeverMoves() {
        List<KeyboardNavigation.RectEntry> w = List.of();
        assertEquals(NONE, switchFocus(w, -1, NEXT, true));
        assertEquals(NONE, switchFocus(w, -1, DOWN, false));
        assertEquals(-1, KeyboardNavigation.selectFirstWidget(w));
    }

    @Test
    void selectFirstOnNonEmptyListIsZero() {
        List<KeyboardNavigation.RectEntry> w = List.of(rect(0, 0));
        assertEquals(0, KeyboardNavigation.selectFirstWidget(w));
        // Single widget: NEXT no-wrap clamps to itself and is handled.
        assertEquals(0, switchFocus(w, 0, NEXT, false));
        assertEquals(NONE, switchFocus(w, 0, DOWN, false));
    }
}
