package io.github.sosgames.engine.ui;

/**
 * Pure controller-focus index math. No gamepad exists in Java, so
 * this is the index logic only; applying focus to actors is left
 * to the integrator's screens.
 */
public final class ControllerFocus {

    private ControllerFocus() {
    }

    // OpenMW mwgui/windowbase.cpp:18-36 @ f4bec41
    /**
     * MWGui::wrap: step index by delta inside [0, max), with the
     * OpenMW quirks kept: an empty range or a non-negative step at
     * least max returns 0; a non-negative step that would leave
     * the range returns 0 (not a modulo wrap); a negative step
     * clamps index to max first, then wraps to max-1 below zero.
     * C++ uses size_t; Java int widens abs(delta) to long so
     * Integer.MIN_VALUE cannot overflow the negation. Negative
     * index inputs are unrepresentable in C++ and follow the same
     * comparisons here.
     */
    public static int wrap(int index, int max, int delta) {
        if (max == 0) {
            return 0;
        }
        if (delta >= 0) {
            int absDelta = delta;
            if (absDelta >= max) {
                return 0;
            } else if (index >= max - absDelta) {
                return 0;
            }
            return index + absDelta;
        }
        long absDelta = -((long) delta);
        long clamped = Math.min((long) index, (long) max);
        if (clamped >= absDelta) {
            return (int) (clamped - absDelta);
        }
        return max - 1;
    }

    // OpenMW mwgui/windowbase.cpp:38-42 @ f4bec41
    /**
     * True when setControllerFocus would apply the focus flag:
     * C++ guards index < size only (size_t is never negative);
     * Java adds the unrepresentable index >= 0 side.
     */
    public static boolean focusState(int index, int size) {
        return index >= 0 && index < size;
    }
}
