package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Clamp bounds for the merged canonical CountDialog
 * (plan Section 2.1): slider+numeric clamp into [1, maxCount];
 * a max under 1 still yields 1. Static helper only, so the
 * test stays headless (no widget construction).
 */
class CountDialogTest {

    @Test
    void clampsBelowOneUpToOne() {
        // countdialog.cpp:62 setCount clamp @ f4bec41
        assertEquals(1, CountDialog.clampCount(0, 10));
        assertEquals(1, CountDialog.clampCount(-5, 10));
    }

    @Test
    void clampsAboveMaxDownToMax() {
        assertEquals(10, CountDialog.clampCount(11, 10));
        assertEquals(10, CountDialog.clampCount(1000, 10));
    }

    @Test
    void keepsInRangeValues() {
        assertEquals(1, CountDialog.clampCount(1, 10));
        assertEquals(5, CountDialog.clampCount(5, 10));
        assertEquals(10, CountDialog.clampCount(10, 10));
    }

    @Test
    void degenerateMaxStillYieldsOne() {
        assertEquals(1, CountDialog.clampCount(1, 1));
        assertEquals(1, CountDialog.clampCount(7, 1));
        assertEquals(1, CountDialog.clampCount(7, 0));
        assertEquals(1, CountDialog.clampCount(0, 0));
        assertEquals(1, CountDialog.clampCount(3, -2));
    }
}
