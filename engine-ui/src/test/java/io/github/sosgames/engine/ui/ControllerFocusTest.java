package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** wrap() table transcribed from windowbase.cpp:18-36 semantics, quirks included. */
class ControllerFocusTest {

    @Test
    void emptyRangeAlwaysZero() {
        // max == 0 returns 0 before any delta handling.
        assertEquals(0, ControllerFocus.wrap(0, 0, 1));
        assertEquals(0, ControllerFocus.wrap(5, 0, -1));
        assertEquals(0, ControllerFocus.wrap(0, 0, 0));
    }

    @Test
    void nonNegativeStepAtLeastMaxReturnsZero() {
        // absDelta >= max -> 0 (windowbase.cpp:25-26).
        assertEquals(0, ControllerFocus.wrap(0, 3, 3));
        assertEquals(0, ControllerFocus.wrap(1, 3, 5));
    }

    @Test
    void nonNegativeStepOffTheEndReturnsZeroNotModulo() {
        // index >= max - absDelta -> 0 (windowbase.cpp:27-28), never index+delta-max.
        assertEquals(0, ControllerFocus.wrap(2, 3, 1)); // 2 >= 3-1=2
        assertEquals(0, ControllerFocus.wrap(3, 3, 1)); // 3 >= 2
        assertEquals(0, ControllerFocus.wrap(4, 5, 2)); // 4 >= 5-2=3
        assertEquals(0, ControllerFocus.wrap(5, 5, 1)); // 5 >= 4
    }

    @Test
    void nonNegativeStepInsideAdds() {
        assertEquals(1, ControllerFocus.wrap(0, 3, 1)); // 0+1
        assertEquals(2, ControllerFocus.wrap(1, 3, 1)); // 1 < 2, so 1+1
        assertEquals(2, ControllerFocus.wrap(0, 5, 2)); // 0+2
        assertEquals(4, ControllerFocus.wrap(2, 5, 2)); // 2 < 3, so 2+2
        assertEquals(0, ControllerFocus.wrap(0, 5, 0)); // zero step stays
        assertEquals(0, ControllerFocus.wrap(-1, 5, 1)); // Java-only negative index: -1+1
    }

    @Test
    void negativeStepSubtractsInside() {
        // index=min(index,max); index>=absDelta -> index-absDelta (windowbase.cpp:31-34).
        assertEquals(1, ControllerFocus.wrap(2, 5, -1)); // 2-1
        assertEquals(1, ControllerFocus.wrap(3, 5, -2)); // 3-2
        assertEquals(0, ControllerFocus.wrap(5, 5, -5)); // clamp 5, 5-5=0
    }

    @Test
    void negativeStepBelowZeroWrapsToLast() {
        // Otherwise max-1 (windowbase.cpp:35).
        assertEquals(4, ControllerFocus.wrap(0, 5, -1)); // 0 < 1 -> 4
        assertEquals(4, ControllerFocus.wrap(1, 5, -2)); // 1 < 2 -> 4
        assertEquals(4, ControllerFocus.wrap(0, 5, -5)); // 0 < 5 -> 4
        assertEquals(4, ControllerFocus.wrap(4, 5, -5)); // 4 < 5 -> 4 (not 0)
    }

    @Test
    void negativeStepClampsIndexToMaxFirst() {
        // wrap(9,5,-1): index clamps to 5, 5>=1 -> 5-1=4.
        assertEquals(4, ControllerFocus.wrap(9, 5, -1));
        assertEquals(4, ControllerFocus.wrap(9, 5, -1));
        // wrap(9,5,-9): clamp 5 < 9 -> max-1=4.
        assertEquals(4, ControllerFocus.wrap(9, 5, -9));
    }

    @Test
    void focusStateGuardsUpperBound() {
        // setControllerFocus applies only when index < size (windowbase.cpp:40).
        assertTrue(ControllerFocus.focusState(0, 3));
        assertTrue(ControllerFocus.focusState(2, 3));
        assertFalse(ControllerFocus.focusState(3, 3));
        assertFalse(ControllerFocus.focusState(0, 0));
        assertFalse(ControllerFocus.focusState(-1, 3));
    }
}
