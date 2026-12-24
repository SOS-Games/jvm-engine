package io.github.sosgames.engine.ui;

/**
 * Pure pin-button state for pinnable windows. OpenMW swaps the
 * pin button skin between PinDown (pinned) and PinUp; here that
 * is the pinSkin name. Widget wiring is the screen's job.
 */
public final class PinState {

    /** Fires once per actual toggle, mirroring onPinToggled. */
    public interface Listener {
        void onPinToggled();
    }

    private boolean pinned = false;
    private boolean pinButtonVisible = true;
    private Listener listener;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean pinned() {
        return pinned;
    }

    // OpenMW mwgui/windowpinnablebase.cpp:17-30 @ f4bec41
    /** Left-button presses toggle and notify; other buttons are ignored. Returns whether it toggled (Java-only convenience). */
    public boolean onPinButtonPressed(boolean leftButton) {
        if (!leftButton) {
            return false;
        }
        pinned = !pinned;
        if (listener != null) {
            listener.onPinToggled();
        }
        return true;
    }

    /** Same as a left-button press. */
    public void toggle() {
        onPinButtonPressed(true);
    }

    // OpenMW mwgui/windowpinnablebase.cpp:32-36 @ f4bec41
    /** Sets pinned through the press path, so listeners fire only on change. */
    public void setPinned(boolean pinned) {
        if (pinned != this.pinned) {
            onPinButtonPressed(true);
        }
    }

    /** Button skin for the current state: PinDown pinned, PinUp unpinned (windowpinnablebase.cpp:24-27). */
    public String pinSkin() {
        return pinned ? "PinDown" : "PinUp";
    }

    public boolean pinButtonVisible() {
        return pinButtonVisible;
    }

    // OpenMW mwgui/windowpinnablebase.cpp:38-41 @ f4bec41 (widget visibility only; no listener in OpenMW)
    public void setPinButtonVisible(boolean visible) {
        this.pinButtonVisible = visible;
    }
}
