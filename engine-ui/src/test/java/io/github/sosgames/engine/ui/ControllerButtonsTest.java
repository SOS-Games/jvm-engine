package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControllerButtonsTest {

    @Test
    void definitionTableMatchesOverlayOrderAndIds() {
        // sButtonDefs order (controllerbuttonsoverlay.cpp:12-41), SDL ids from SDL2 enum order.
        List<ControllerButtons.ButtonDefinition> defs = ControllerButtons.DEFINITIONS;
        assertEquals(15, defs.size());
        String[] names = {"A", "B", "Dpad", "L1", "L2", "L3", "LStick", "Menu", "R1", "R2", "R3", "RStick", "View", "X", "Y"};
        for (int i = 0; i < names.length; i++) {
            assertEquals(names[i], defs.get(i).name(), "row " + i);
            assertEquals(i, defs.get(i).button().ordinal(), "row " + i);
        }
        // Dpad uses DPAD_UP=11; L2 is axis TRIGGERLEFT=4; Menu is BACK=4; View is START=6; RStick is axis RIGHTY=3.
        assertEquals(11, defs.get(2).sdlId());
        assertEquals(ControllerButtons.InputType.Axis, defs.get(4).inputType());
        assertEquals(4, defs.get(4).sdlId());
        assertEquals(4, defs.get(7).sdlId());
        assertEquals(6, defs.get(12).sdlId());
        assertEquals(3, defs.get(11).sdlId());
        // LStick is axis LEFTY=1; L1 is LEFTSHOULDER=9.
        assertEquals(1, defs.get(6).sdlId());
        assertEquals(9, defs.get(3).sdlId());
    }

    @Test
    void labelsDefaultEmptyAndOverlayHidden() {
        ControllerButtons.Labels labels = new ControllerButtons.Labels();
        assertEquals("", labels.a);
        assertEquals("", labels.y);
        ControllerButtons buttons = new ControllerButtons();
        assertEquals(0, buttons.setButtons(labels));
        assertFalse(buttons.isOverlayVisible());
        assertFalse(buttons.isVisible(ControllerButtons.Button.A));
        assertNull(buttons.caption(ControllerButtons.Button.A));
    }

    @Test
    void visibleCountCountsNonEmptyLabels() {
        ControllerButtons.Labels labels = new ControllerButtons.Labels();
        labels.a = "OK";
        labels.x = "Jump";
        ControllerButtons buttons = new ControllerButtons();
        // Two non-empty captions -> updateButton returns 1+1, overlay shows (count>0).
        assertEquals(2, buttons.setButtons(labels));
        assertTrue(buttons.isOverlayVisible());
        assertTrue(buttons.isVisible(ControllerButtons.Button.A));
        assertTrue(buttons.isVisible(ControllerButtons.Button.X));
        assertFalse(buttons.isVisible(ControllerButtons.Button.B));
        assertEquals("OK", buttons.caption(ControllerButtons.Button.A));
        assertEquals("Jump", buttons.caption(ControllerButtons.Button.X));
    }

    @Test
    void hidingDoesNotClearStoredCaption() {
        ControllerButtons buttons = new ControllerButtons();
        ControllerButtons.Labels shown = new ControllerButtons.Labels();
        shown.a = "OK";
        buttons.setButtons(shown);
        // All-empty set hides A again (return 0) but OpenMW never clears the caption text.
        assertEquals(0, buttons.setButtons(new ControllerButtons.Labels()));
        assertFalse(buttons.isVisible(ControllerButtons.Button.A));
        assertFalse(buttons.isOverlayVisible());
        assertEquals("OK", buttons.caption(ControllerButtons.Button.A));
    }

    @Test
    void nullLabelsHideOverlayButKeepButtonState() {
        // setButtons(nullptr) skips the loop (cpp:73) yet still hides the overlay (count stays 0).
        ControllerButtons buttons = new ControllerButtons();
        ControllerButtons.Labels shown = new ControllerButtons.Labels();
        shown.b = "Back";
        buttons.setButtons(shown);
        assertEquals(0, buttons.setButtons(null));
        assertFalse(buttons.isOverlayVisible());
        assertTrue(buttons.isVisible(ControllerButtons.Button.B));
    }

    @Test
    void updateButtonReturnsVisibility() {
        ControllerButtons buttons = new ControllerButtons();
        assertEquals(0, buttons.updateButton(ControllerButtons.Button.B, ""));
        assertFalse(buttons.isVisible(ControllerButtons.Button.B));
        assertEquals(1, buttons.updateButton(ControllerButtons.Button.B, "Back"));
        assertTrue(buttons.isVisible(ControllerButtons.Button.B));
        assertEquals("Back", buttons.caption(ControllerButtons.Button.B));
        // Null reads as empty in Java (C++ strings cannot be null).
        assertEquals(0, buttons.updateButton(ControllerButtons.Button.B, null));
        assertFalse(buttons.isVisible(ControllerButtons.Button.B));
    }

    @Test
    void heightIsPlaceholderZero() {
        assertEquals(0, new ControllerButtons().getHeight());
    }
}
