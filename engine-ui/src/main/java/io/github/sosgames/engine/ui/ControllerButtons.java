package io.github.sosgames.engine.ui;

import java.util.List;

/**
 * Pure controller-button label table and visibility model for
 * the controller-buttons overlay. No gamepad input exists in
 * Java; icons and layout stay with the integrator. SDL ids are
 * the SDL_GameControllerButton/Axis enum values (SDL2 header
 * order: INVALID -1, then sequential), stored per definition
 * exactly as sButtonDefs pairs them with overlay fields.
 */
public final class ControllerButtons {

    /** Overlay button slots in ButtonDefinition table order (controllerbuttonsoverlay.hpp:24-42). */
    public enum Button {
        A, B, Dpad, L1, L2, L3, LStick, Menu, R1, R2, R3, RStick, View, X, Y
    }

    public enum InputType {
        Button, Axis
    }

    /** One row of sButtonDefs: overlay button, caption name, input kind, SDL button or axis id. */
    public record ButtonDefinition(Button button, String name, InputType inputType, int sdlId) {
    }

    // SDL_GameControllerButton values (SDL_gamecontroller.h:744-769).
    public static final int SDL_BUTTON_A = 0;
    public static final int SDL_BUTTON_B = 1;
    public static final int SDL_BUTTON_X = 2;
    public static final int SDL_BUTTON_Y = 3;
    public static final int SDL_BUTTON_BACK = 4;
    public static final int SDL_BUTTON_START = 6;
    public static final int SDL_BUTTON_LEFTSTICK = 7;
    public static final int SDL_BUTTON_RIGHTSTICK = 8;
    public static final int SDL_BUTTON_LEFTSHOULDER = 9;
    public static final int SDL_BUTTON_RIGHTSHOULDER = 10;
    public static final int SDL_BUTTON_DPAD_UP = 11;

    // SDL_GameControllerAxis values (SDL_gamecontroller.h:635-645).
    public static final int SDL_AXIS_LEFTY = 1;
    public static final int SDL_AXIS_RIGHTY = 3;
    public static final int SDL_AXIS_TRIGGERLEFT = 4;
    public static final int SDL_AXIS_TRIGGERRIGHT = 5;

    // OpenMW mwgui/controllerbuttonsoverlay.cpp:11-42 @ f4bec41
    /** The 15 button definitions in sButtonDefs order, each paired with its ControllerButtons label field. */
    public static final List<ButtonDefinition> DEFINITIONS = List.of(
            new ButtonDefinition(Button.A, "A", InputType.Button, SDL_BUTTON_A),
            new ButtonDefinition(Button.B, "B", InputType.Button, SDL_BUTTON_B),
            new ButtonDefinition(Button.Dpad, "Dpad", InputType.Button, SDL_BUTTON_DPAD_UP),
            new ButtonDefinition(Button.L1, "L1", InputType.Button, SDL_BUTTON_LEFTSHOULDER),
            new ButtonDefinition(Button.L2, "L2", InputType.Axis, SDL_AXIS_TRIGGERLEFT),
            new ButtonDefinition(Button.L3, "L3", InputType.Button, SDL_BUTTON_LEFTSTICK),
            new ButtonDefinition(Button.LStick, "LStick", InputType.Axis, SDL_AXIS_LEFTY),
            new ButtonDefinition(Button.Menu, "Menu", InputType.Button, SDL_BUTTON_BACK),
            new ButtonDefinition(Button.R1, "R1", InputType.Button, SDL_BUTTON_RIGHTSHOULDER),
            new ButtonDefinition(Button.R2, "R2", InputType.Axis, SDL_AXIS_TRIGGERRIGHT),
            new ButtonDefinition(Button.R3, "R3", InputType.Button, SDL_BUTTON_RIGHTSTICK),
            new ButtonDefinition(Button.RStick, "RStick", InputType.Axis, SDL_AXIS_RIGHTY),
            new ButtonDefinition(Button.View, "View", InputType.Button, SDL_BUTTON_START),
            new ButtonDefinition(Button.X, "X", InputType.Button, SDL_BUTTON_X),
            new ButtonDefinition(Button.Y, "Y", InputType.Button, SDL_BUTTON_Y));

    // OpenMW mwgui/windowbase.hpp:20-37 @ f4bec41
    /** Per-window button captions (mA..mY); empty string hides the button. Null is treated as empty in Java. */
    public static final class Labels {
        public String a = "";
        public String b = "";
        public String dpad = "";
        public String l1 = "";
        public String l2 = "";
        public String l3 = "";
        public String lStick = "";
        public String menu = "";
        public String r1 = "";
        public String r2 = "";
        public String r3 = "";
        public String rStick = "";
        public String view = "";
        public String x = "";
        public String y = "";
    }

    private final boolean[] visibleByButton = new boolean[Button.values().length];
    private final String[] captionByButton = new String[Button.values().length];
    private boolean overlayVisible = false;

    private static String labelFor(Labels labels, Button button) {
        return switch (button) {
            case A -> labels.a;
            case B -> labels.b;
            case Dpad -> labels.dpad;
            case L1 -> labels.l1;
            case L2 -> labels.l2;
            case L3 -> labels.l3;
            case LStick -> labels.lStick;
            case Menu -> labels.menu;
            case R1 -> labels.r1;
            case R2 -> labels.r2;
            case R3 -> labels.r3;
            case RStick -> labels.rStick;
            case View -> labels.view;
            case X -> labels.x;
            case Y -> labels.y;
        };
    }

    // OpenMW mwgui/controllerbuttonsoverlay.cpp:70-82 @ f4bec41
    /**
     * Applies a label set: sums the per-button results and shows
     * the overlay only when the count is positive. A null label
     * set hides the overlay and leaves per-button state
     * untouched, as in OpenMW (the loop is skipped entirely).
     * Returns the visible count.
     */
    public int setButtons(Labels buttons) {
        int buttonCount = 0;
        if (buttons != null) {
            for (ButtonDefinition row : DEFINITIONS) {
                buttonCount += updateButton(row.button(), labelFor(buttons, row.button()));
            }
        }
        overlayVisible = buttonCount > 0;
        return buttonCount;
    }

    // OpenMW mwgui/controllerbuttonsoverlay.cpp:90-105 @ f4bec41
    /** Empty (or null) caption hides the button and returns 0; otherwise shows it, stores the caption, returns 1. */
    public int updateButton(Button button, String buttonStr) {
        int index = button.ordinal();
        if (buttonStr == null || buttonStr.isEmpty()) {
            visibleByButton[index] = false;
            return 0;
        }
        visibleByButton[index] = true;
        captionByButton[index] = buttonStr;
        return 1;
    }

    public boolean isVisible(Button button) {
        return visibleByButton[button.ordinal()];
    }

    /** Last caption shown for the button (null if never shown); hiding does not clear it, as in OpenMW. */
    public String caption(Button button) {
        return captionByButton[button.ordinal()];
    }

    public boolean isOverlayVisible() {
        return overlayVisible;
    }

    // OpenMW mwgui/controllerbuttonsoverlay.cpp:64-68 @ f4bec41
    /** Placeholder 0: OpenMW returns the layout window height; no layout exists in this model (accepted stub). */
    public int getHeight() {
        return 0;
    }
}
