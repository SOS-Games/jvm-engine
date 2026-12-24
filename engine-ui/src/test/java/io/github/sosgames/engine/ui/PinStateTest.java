package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinStateTest {

    @Test
    void startsUnpinnedWithPinUpSkin() {
        PinState state = new PinState();
        assertFalse(state.pinned());
        assertEquals("PinUp", state.pinSkin());
        assertTrue(state.pinButtonVisible());
    }

    @Test
    void leftPressTogglesAndNotifiesEachTime() {
        PinState state = new PinState();
        int[] notifications = {0};
        state.setListener(() -> notifications[0]++);
        assertTrue(state.onPinButtonPressed(true));
        assertTrue(state.pinned());
        assertEquals("PinDown", state.pinSkin());
        assertEquals(1, notifications[0]);
        assertTrue(state.onPinButtonPressed(true));
        assertFalse(state.pinned());
        assertEquals("PinUp", state.pinSkin());
        assertEquals(2, notifications[0]);
    }

    @Test
    void nonLeftPressIsIgnored() {
        // windowpinnablebase.cpp:19-20 returns unless the button is Left.
        PinState state = new PinState();
        int[] notifications = {0};
        state.setListener(() -> notifications[0]++);
        assertFalse(state.onPinButtonPressed(false));
        assertFalse(state.pinned());
        assertEquals(0, notifications[0]);
    }

    @Test
    void setPinnedFiresOnlyOnChange() {
        // setPinned routes through the press path only when the value differs (cpp:34-35).
        PinState state = new PinState();
        int[] notifications = {0};
        state.setListener(() -> notifications[0]++);
        state.setPinned(false); // already false: nothing.
        assertEquals(0, notifications[0]);
        state.setPinned(true);
        assertTrue(state.pinned());
        assertEquals(1, notifications[0]);
        state.setPinned(true); // idempotent: nothing.
        assertEquals(1, notifications[0]);
        state.setPinned(false);
        assertFalse(state.pinned());
        assertEquals(2, notifications[0]);
    }

    @Test
    void toggleMatchesLeftPress() {
        PinState state = new PinState();
        state.toggle();
        assertTrue(state.pinned());
        state.toggle();
        assertFalse(state.pinned());
    }

    @Test
    void pinButtonVisibilityIsPlainState() {
        PinState state = new PinState();
        int[] notifications = {0};
        state.setListener(() -> notifications[0]++);
        state.setPinButtonVisible(false);
        assertFalse(state.pinButtonVisible());
        state.setPinButtonVisible(true);
        assertTrue(state.pinButtonVisible());
        assertEquals(0, notifications[0]);
    }
}
