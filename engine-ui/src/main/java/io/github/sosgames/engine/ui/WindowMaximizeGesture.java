package io.github.sosgames.engine.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Shift-double-click maximize gesture for tracked windows, ported
 * from OpenMW @ f4bec41.
 *
 * <p>Upstream wires MyGUI's double-click event on the title
 * button ({@code SupportDoubleClick} skin widget) to
 * {@code WindowBase::onDoubleClick}, which delegates to
 * {@code onTitleDoubleClicked}: if shift is pressed, the window
 * manager toggles the window's maximized state. The flag flip
 * itself is already ported as
 * {@link io.github.jvmmw.settings.WindowRectSettings#toggleMaximized};
 * this class ports only the gesture detection half and invokes a
 * caller-supplied toggle action when the gesture fires.
 *
 * <p>scene2d {@code touchDown} carries no tap count, so taps are
 * counted manually against {@link #DOUBLE_TAP_NANOS}, mirroring
 * the precedent in {@code LocalMapView} (the libGDX
 * ClickListener 0.4s consecutive-tap interval). The clock and
 * shift state are injected suppliers so the detector is testable
 * without libGDX; the parent wiring constructs it with the real
 * input state, e.g.
 * {@code new WindowMaximizeGesture(TimeUtils::nanoTime,
 * () -> Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
 * || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)))}.
 *
 * <p>{@link #touchDown} returns {@code true} exactly once per
 * completed shift-double-click; {@link #maximizeListener} runs
 * its toggle action at that point and consumes the event. A
 * first tap (and a second tap without shift, or after the
 * window) returns {@code false}, so a following drag can start
 * normally, as with the title drag listener.
 */
public final class WindowMaximizeGesture {

    /**
     * Consecutive-tap interval, 0.4s in nanoseconds (libGDX
     * ClickListener convention, as at {@code LocalMapView}; the
     * upstream double-click interval is MyGUI-internal and has
     * no constant in windowbase.cpp).
     */
    public static final long DOUBLE_TAP_NANOS = 400_000_000L;

    private final LongSupplier nanoClock;
    private final BooleanSupplier shiftDown;
    private int tapCount;
    private long lastTapNanos;

    public WindowMaximizeGesture(LongSupplier nanoClock, BooleanSupplier shiftDown) {
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.shiftDown = Objects.requireNonNull(shiftDown, "shiftDown");
    }

    // OpenMW mwgui/windowbase.cpp:65-69 @ f4bec41 (onTitleDoubleClicked:
    // shift pressed -> toggleMaximized), reached via onDoubleClick
    // (:71-74). The 400ms tap window above is the libGDX replacement
    // for MyGUI's double-click event (see class doc).
    //
    // Branch order mirrors the contract: non-primary pointer/button
    // is ignored with state untouched; a first tap (or a tap after
    // the window, or after a firing) only records the tap and
    // returns false so a drag may start; a second tap inside the
    // window fires only when shift is down at that moment, resets
    // the count, and returns true; a second tap without shift
    // restarts the count at 1 from this tap (the `>` comparison
    // makes exactly DOUBLE_TAP_NANOS still inside the window, as
    // at LocalMapView).
    public boolean touchDown(int pointer, int button) {
        if (pointer != 0 || button != 0) {
            return false;
        }
        long now = nanoClock.getAsLong();
        if (tapCount == 0 || now - lastTapNanos > DOUBLE_TAP_NANOS) {
            tapCount = 1;
            lastTapNanos = now;
            return false;
        }
        lastTapNanos = now;
        if (!shiftDown.getAsBoolean()) {
            tapCount = 1;
            return false;
        }
        tapCount = 0;
        return true;
    }

    /**
     * Batch-next21 slice 3: plain-double-click half, mirroring
     * {@link #touchDown} with the shift gate inverted. Fires (true,
     * count reset) only on a second tap inside the window with shift
     * NOT down; a shift second tap returns false so the maximize
     * half keeps precedence; a first tap returns false so a drag
     * can start. Each screen uses its OWN gesture instance for the
     * toggle listener, attached after the maximize listener and
     * before the drag listener.
     */
    public boolean touchDownPlainDoubleTap(int pointer, int button) {
        if (pointer != 0 || button != 0) {
            return false;
        }
        long now = nanoClock.getAsLong();
        if (tapCount == 0 || now - lastTapNanos > DOUBLE_TAP_NANOS) {
            tapCount = 1;
            lastTapNanos = now;
            return false;
        }
        lastTapNanos = now;
        if (shiftDown.getAsBoolean()) {
            // Shift second tap belongs to the maximize half; restart
            // the plain count from this tap.
            tapCount = 1;
            return false;
        }
        tapCount = 0;
        return true;
    }

    /**
     * Batch-next21 slice 3: plain-double-click adapter mirroring
     * {@link #maximizeListener}; runs onToggle once when
     * {@link #touchDownPlainDoubleTap} fires and consumes the event.
     * Every non-firing press returns false so the title drag
     * listener can still start.
     */
    public static InputListener toggleListener(WindowMaximizeGesture gesture, Runnable onToggle) {
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(onToggle, "onToggle");
        return new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (!gesture.touchDownPlainDoubleTap(pointer, button)) {
                    return false;
                }
                onToggle.run();
                return true;
            }
        };
    }

    // OpenMW mwgui/windowbase.cpp:53-62 @ f4bec41 (SupportDoubleClick
    // button wiring to onDoubleClick) and :71-74 (onDoubleClick ->
    // onTitleDoubleClicked) @ f4bec41. libGDX adapter: forwards
    // pointer/button to the gesture; when the gesture fires
    // (shift-double-click), runs onToggle once — the parent's
    // toggleMaximized body (windowmanagerimp.cpp:1942-1960, flag
    // flip :1959 @ f4bec41) — and returns true (consumed).
    // Every non-firing press returns false so the title drag
    // listener can still start.
    public static InputListener maximizeListener(WindowMaximizeGesture gesture, Runnable onToggle) {
        Objects.requireNonNull(gesture, "gesture");
        Objects.requireNonNull(onToggle, "onToggle");
        return new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (!gesture.touchDown(pointer, button)) {
                    return false;
                }
                onToggle.run();
                return true;
            }
        };
    }
}
