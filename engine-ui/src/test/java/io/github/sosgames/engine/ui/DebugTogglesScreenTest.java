package io.github.sosgames.engine.ui;


import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Headless rows for the F11 debug window toggle captions
 * (owner decision U-8: debug toggles moved off F4-F10 into the
 * window; F5 quicksave, F9 quickload). The screen wiring itself
 * needs a live stage and closes out GL-manual; the caption model
 * is pinned here like {@code DebugWindowScreen.tabCaption}.
 */
class DebugTogglesScreenTest {
    @Test
    void captionShowsLiveOnOffState() {
        boolean[] on = {false};
        DebugTogglesScreen.Toggle toggle = new DebugTogglesScreen.Toggle(
            "Pathgrid", () -> on[0], () -> on[0] = !on[0]);
        assertEquals("Pathgrid: off", DebugTogglesScreen.buttonCaption(toggle));
        toggle.action().run();
        assertEquals("Pathgrid: on", DebugTogglesScreen.buttonCaption(toggle));
    }

    @Test
    void captionKeepsLabelVerbatim() {
        DebugTogglesScreen.Toggle toggle = new DebugTogglesScreen.Toggle(
            "Bullet colliders", () -> true, () -> {
            });
        assertEquals("Bullet colliders: on", DebugTogglesScreen.buttonCaption(toggle));
        assertFalse(DebugTogglesScreen.buttonCaption(toggle).contains("off"));
    }
}
