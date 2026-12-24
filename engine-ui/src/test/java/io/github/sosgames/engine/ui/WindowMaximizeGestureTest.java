package io.github.sosgames.engine.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WindowMaximizeGesture hand-computed cases from OpenMW @ f4bec41:
 * onTitleDoubleClicked (windowbase.cpp:65-69, shift gate) reached
 * via onDoubleClick (:71-74). No OpenMW unit test covers the
 * double-click (GUI code only), so expectations are arithmetic
 * from the ported branch order, shown per case. The 400ms tap
 * window is the libGDX ClickListener convention (LocalMapView
 * precedent), not an OpenMW constant. "Fires" = touchDown returns
 * true (the maximizeListener then runs its toggle action).
 *
 * <p>Batch-next21 slice 3 appended rows (plain-double-click half,
 * hand-computed the same way): parent-owned wiring mirrored here,
 * never claimed present in the tree as read at 37875c6+next20 --
 * WindowMaximizeGesture.touchDownPlainDoubleTap(pointer, button)
 * and toggleListener(gesture, onToggle) mirroring touchDown /
 * maximizeListener (WindowMaximizeGesture.java:76-117 today), each
 * screen attaching the toggle listener on its OWN gesture instance
 * after the maximize listener, and the four screens'
 * setSettingsStore saveHidden writer (loadHidden seeding gated on
 * the GL unhide loop, droppable as a deferred half). These rows do
 * not compile until the parent adds the plain half. Upstream
 * anchors @ f4bec41: mwgui/windowmanagerimp.cpp:677-683,708-718
 * (hidden derive in UiStack rows); mwgui/mapwindow.cpp:1274-1282
 * (plain title double-click toggle; exact path per contract).
 * // OpenMW apps/openmw/mwgui/windowmanagerimp.cpp:677-683 @ f4bec41
 * The [Windows] hidden settings round-trip is already pinned by
 * WindowRectSettingsTest:147-156; screen writer/seeding wiring is
 * parent-owned GL-manual, not exercised here.
 */
class WindowMaximizeGestureTest {

    @BeforeAll
    static void initGdx() {
        UiTestSupport.initGdx();
    }

    /** Fake clock/shift pair driving one gesture under test. */
    private static final class Fixture {
        final AtomicLong now = new AtomicLong();
        final AtomicBoolean shift = new AtomicBoolean();
        final WindowMaximizeGesture gesture = new WindowMaximizeGesture(now::get, shift::get);
        // Batch-next21 slice 3: the parent wires each screen's
        // toggle listener on its OWN gesture instance (contract
        // step 3) sharing the clock/shift suppliers, so plain rows
        // drive this second instance and precedence rows feed both.
        final WindowMaximizeGesture toggleGesture = new WindowMaximizeGesture(now::get, shift::get);

        /** Primary-pointer press at {@code atNanos} with the given shift state. */
        boolean tap(long atNanos, boolean shiftDown) {
            now.set(atNanos);
            shift.set(shiftDown);
            return gesture.touchDown(0, 0);
        }

        /** Plain-double-click press on the toggle gesture instance. */
        boolean plainTap(long atNanos, boolean shiftDown) {
            now.set(atNanos);
            shift.set(shiftDown);
            return toggleGesture.touchDownPlainDoubleTap(0, 0);
        }
    }

    // a. Tap 1 never fires; tap 2 inside the window with shift
    // down fires once: tap1 at 0ms (records only, returns false);
    // tap2 at 100ms: 100ms - 0ms = 100ms <= 400ms and shift held
    // at the second tap -> true.
    @Test
    void firstTapRecordsSecondTapWithShiftFires() {
        Fixture f = new Fixture();
        assertFalse(f.tap(0L, false));
        assertTrue(f.tap(100_000_000L, true));
    }

    @Test
    void doubleTapWindowIs400ms() {
        assertEquals(400_000_000L, WindowMaximizeGesture.DOUBLE_TAP_NANOS);
    }

    // b. Shift is consulted at the second tap: shift held on
    // tap1 but released by tap2 (tap2 at 100ms, no shift) does
    // not fire. The count restarts at 1 from tap2, so a third
    // tap with shift at 200ms (200ms - 100ms = 100ms <= 400ms)
    // pairs with tap2 and fires.
    @Test
    void shiftMustBeDownAtSecondTap() {
        Fixture f = new Fixture();
        assertFalse(f.tap(0L, true));
        assertFalse(f.tap(100_000_000L, false));
        assertTrue(f.tap(200_000_000L, true));
    }

    // c. No shift at all: neither tap fires, and the restarted
    // count still needs a fresh in-window pair — tap3 (shift)
    // at 200ms pairs with the restarted tap2 at 100ms and
    // fires (see b); a lone tap after a no-shift pair is tap1.
    @Test
    void secondTapWithoutShiftDoesNotFire() {
        Fixture f = new Fixture();
        assertFalse(f.tap(0L, false));
        assertFalse(f.tap(100_000_000L, false));
        assertTrue(f.tap(200_000_000L, true));
    }

    // d. Late second tap: tap2 at 500ms is 500ms - 0ms = 500ms
    // > 400ms, so it restarts the count at 1 instead of firing
    // even with shift held; tap3 at 600ms (600-500 = 100ms
    // <= 400ms) is the new second tap and fires.
    @Test
    void secondTapAfterWindowRestartsCount() {
        Fixture f = new Fixture();
        assertFalse(f.tap(0L, false));
        assertFalse(f.tap(500_000_000L, true));
        assertTrue(f.tap(600_000_000L, true));
    }

    // e. Boundary: exactly 400ms is inside (the comparison is
    // `>`, as at LocalMapView): 400_000_000 - 0 = 400_000_000 is
    // not > DOUBLE_TAP_NANOS, so tap2 with shift fires. One
    // nanosecond later (400_000_001 - 0 > 400_000_000) is late.
    @Test
    void exactlyAtWindowBoundaryStillFires() {
        Fixture inside = new Fixture();
        assertFalse(inside.tap(0L, false));
        assertTrue(inside.tap(400_000_000L, true));

        Fixture outside = new Fixture();
        assertFalse(outside.tap(0L, false));
        assertFalse(outside.tap(400_000_001L, true));
    }

    // f. Pointer/button discipline: non-primary presses return
    // false and leave state untouched. A filtered press before
    // any tap does not count as tap1 (the 100ms press is tap1,
    // the 200ms press fires); filtered presses between tap1
    // (0ms) and tap2 (200ms) at 100ms do not disturb the pair.
    @Test
    void nonPrimaryPointerOrButtonIgnoredWithStateUntouched() {
        Fixture f = new Fixture();
        f.now.set(0L);
        f.shift.set(true);
        assertFalse(f.gesture.touchDown(1, 0));
        assertFalse(f.gesture.touchDown(0, 1));
        assertFalse(f.tap(100_000_000L, true));
        assertTrue(f.tap(200_000_000L, true));

        Fixture g = new Fixture();
        assertFalse(g.tap(0L, false));
        g.now.set(100_000_000L);
        g.shift.set(true);
        assertFalse(g.gesture.touchDown(1, 0));
        assertFalse(g.gesture.touchDown(0, 2));
        assertTrue(g.tap(200_000_000L, true));
    }

    // g. Count resets after firing: after the fire at 100ms,
    // the 150ms press (150-100 = 50ms later) is a new tap1 and
    // does not fire; the 200ms press (200-150 = 50ms <= 400ms)
    // is the new tap2 and fires again — exactly two fires.
    @Test
    void countResetsAfterFiring() {
        Fixture f = new Fixture();
        int fires = 0;
        if (f.tap(0L, false)) {
            fires++;
        }
        if (f.tap(100_000_000L, true)) {
            fires++;
        }
        assertFalse(f.tap(150_000_000L, true));
        if (f.tap(200_000_000L, true)) {
            fires++;
        }
        assertEquals(2, fires);
    }

    // h. Listener adapter: tap1 returns false and runs nothing;
    // tap2 with shift (100ms - 0ms <= 400ms) returns true
    // (consumed) and runs the toggle exactly once; the next
    // press is a fresh tap1 (reset), the one after fires again.
    @Test
    void maximizeListenerRunsToggleOncePerShiftDoubleClick() {
        Fixture f = new Fixture();
        AtomicInteger toggles = new AtomicInteger();
        InputListener listener = WindowMaximizeGesture.maximizeListener(
                f.gesture, toggles::incrementAndGet);
        InputEvent event = new InputEvent();

        f.now.set(0L);
        f.shift.set(true);
        assertFalse(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(0, toggles.get());

        f.now.set(100_000_000L);
        assertTrue(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(1, toggles.get());

        f.now.set(150_000_000L);
        assertFalse(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(1, toggles.get());

        f.now.set(200_000_000L);
        assertTrue(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(2, toggles.get());
    }

    // i. Null seams rejected (Java guard, WindowChrome style).
    @Test
    void nullArgumentsRejected() {
        assertThrows(NullPointerException.class,
                () -> new WindowMaximizeGesture(null, () -> false));
        assertThrows(NullPointerException.class,
                () -> new WindowMaximizeGesture(() -> 0L, null));
        WindowMaximizeGesture gesture = new WindowMaximizeGesture(() -> 0L, () -> false);
        assertThrows(NullPointerException.class,
                () -> WindowMaximizeGesture.maximizeListener(null, () -> { }));
        assertThrows(NullPointerException.class,
                () -> WindowMaximizeGesture.maximizeListener(gesture, null));
    }

    // j. Plain second tap fires once (batch-next21 slice 3): tap1
    // at 0ms records only and returns false (drag can start);
    // tap2 at 100ms (100ms - 0ms = 100ms <= 400ms) with shift NOT
    // down returns true and resets the count; tap3 at 150ms is a
    // new tap1 (false); tap4 at 200ms (200-150 = 100ms <= 400ms)
    // pairs with tap3 and fires again -- exactly two fires.
    @Test
    void plainSecondTapWithoutShiftFiresOnceAndResets() {
        Fixture f = new Fixture();
        assertFalse(f.plainTap(0L, false));
        assertTrue(f.plainTap(100_000_000L, false));
        assertFalse(f.plainTap(150_000_000L, false));
        assertTrue(f.plainTap(200_000_000L, false));
    }

    // k. Toggle listener adapter, mirroring row h: tap1 returns
    // false and runs nothing; tap2 plain (100ms - 0ms <= 400ms,
    // no shift) returns true (consumed) and runs the toggle
    // exactly once; the next press is a fresh tap1 (reset), the
    // one after (200-150 = 50ms <= 400ms) fires again.
    @Test
    void toggleListenerRunsToggleOncePerPlainDoubleClick() {
        Fixture f = new Fixture();
        AtomicInteger toggles = new AtomicInteger();
        InputListener listener = WindowMaximizeGesture.toggleListener(
                f.toggleGesture, toggles::incrementAndGet);
        InputEvent event = new InputEvent();

        f.now.set(0L);
        f.shift.set(false);
        assertFalse(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(0, toggles.get());

        f.now.set(100_000_000L);
        assertTrue(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(1, toggles.get());

        f.now.set(150_000_000L);
        assertFalse(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(1, toggles.get());

        f.now.set(200_000_000L);
        assertTrue(listener.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(2, toggles.get());
    }

    // l. Shift precedence (batch-next21 slice 3): both gesture
    // instances see every tap (the screen's own-instance wiring).
    // Tap1 at 0ms records on both, neither fires. Tap2 at 100ms
    // (100ms - 0ms <= 400ms) with shift down: the maximize half
    // fires (returns true, runs once) and the plain half returns
    // false with its toggle silent, so maximize keeps precedence.
    @Test
    void shiftSecondTapFiresMaximizeOnlyToggleSilent() {
        Fixture f = new Fixture();
        AtomicInteger maximizes = new AtomicInteger();
        AtomicInteger toggles = new AtomicInteger();
        InputListener maximize = WindowMaximizeGesture.maximizeListener(
                f.gesture, maximizes::incrementAndGet);
        InputListener toggle = WindowMaximizeGesture.toggleListener(
                f.toggleGesture, toggles::incrementAndGet);
        InputEvent event = new InputEvent();

        f.now.set(0L);
        f.shift.set(false);
        assertFalse(maximize.touchDown(event, 10f, 10f, 0, 0));
        assertFalse(toggle.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(0, maximizes.get());
        assertEquals(0, toggles.get());

        f.now.set(100_000_000L);
        f.shift.set(true);
        assertTrue(maximize.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(1, maximizes.get());
        assertFalse(toggle.touchDown(event, 10f, 10f, 0, 0));
        assertEquals(0, toggles.get());

        // Direct half as well: a shift second tap on the plain
        // detector alone returns false (100ms - 0ms <= 400ms, but
        // the shift gate withholds the fire).
        Fixture g = new Fixture();
        assertFalse(g.plainTap(0L, false));
        assertFalse(g.plainTap(100_000_000L, true));
    }

    // m. First tap never fires either half: both instances start
    // at tapCount 0, so the press at 0ms only records tap1 and
    // returns false regardless of shift, leaving drag free to
    // start (contract step 3: first tap returns false).
    @Test
    void firstTapNeverFiresEitherHalf() {
        Fixture f = new Fixture();
        assertFalse(f.tap(0L, true));
        assertFalse(f.plainTap(0L, true));

        Fixture g = new Fixture();
        assertFalse(g.plainTap(0L, false));
        assertFalse(g.tap(0L, false));
    }

    // n. Late plain second tap restarts the count: tap2 at 500ms
    // is 500ms - 0ms = 500ms > 400ms, so it records a fresh tap1
    // instead of firing; tap3 at 600ms (600-500 = 100ms <= 400ms)
    // with no shift is the new second tap and fires.
    @Test
    void plainTapAfterWindowRestartsCount() {
        Fixture f = new Fixture();
        assertFalse(f.plainTap(0L, false));
        assertFalse(f.plainTap(500_000_000L, false));
        assertTrue(f.plainTap(600_000_000L, false));
    }
}
