package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Scripted dt sequences from screenfader.cpp semantics.
 * Recorded events are (effectiveAlpha, visible) listener calls;
 * at factor 1 effective alpha equals current alpha.
 */
class ScreenFaderModelTest {
    private static final float EPS = 0.0001f;

    private record Event(float alpha, boolean visible) {
    }

    private static final class Recorder implements ScreenFaderModel.Listener {
        private final List<Event> events = new ArrayList<>();

        @Override
        public void onAlphaChanged(float effectiveAlpha, boolean visible) {
            events.add(new Event(effectiveAlpha, visible));
        }
    }

    private static ScreenFaderModel modelWith(Recorder recorder) {
        ScreenFaderModel model = new ScreenFaderModel();
        model.setListener(recorder);
        return model;
    }

    @Test
    void fadeInStepsByDtOverTargetTime() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.fadeIn(2f, 0f);
        assertFalse(model.isEmpty());
        // Frame 1: remaining==targetTime so the delay test (>) is false; alpha += 1/2*(1-0)=0.5.
        model.onFrameStart(1f);
        assertEquals(0.5f, model.getCurrentAlpha(), EPS);
        // Frame 2: alpha += 1/2*1 -> 1.0 (clamped at target); remaining hits 0.
        model.onFrameStart(1f);
        assertEquals(1f, model.getCurrentAlpha(), EPS);
        assertFalse(model.isEmpty());
        // Frame 3: remaining<=0 snaps (already 1, no event) and pops the op.
        model.onFrameStart(0.1f);
        assertTrue(model.isEmpty());
        assertEquals(2, recorder.events.size());
        assertEvent(recorder.events.get(0), 0.5f, true);
        assertEvent(recorder.events.get(1), 1f, true);
    }

    @Test
    void delayPhaseBurnsTimeBeforeFading() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.queue(0f, 1f, 0f); // zero-time snap ahead of any queue: alpha=1.
        recorder.events.clear();
        model.fadeTo(0, 2f, 1f); // target 0 over 2s after 1s delay; remaining starts 3.
        model.onFrameStart(0.5f); // remaining 3>2: delay burn -> 2.5, no event.
        model.onFrameStart(0.5f); // remaining 2.5>2: -> 2.0, no event.
        assertEquals(1f, model.getCurrentAlpha(), EPS);
        assertEquals(0, recorder.events.size());
        // Frame 3: remaining==2 not >2, fade step: 1 - (0.5/2)*(1-0)=1-0.25=0.75.
        model.onFrameStart(0.5f);
        assertEquals(0.75f, model.getCurrentAlpha(), EPS);
        assertEquals(1, recorder.events.size());
        assertEvent(recorder.events.get(0), 0.75f, true);
    }

    @Test
    void overshootClampsAtTarget() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.fadeIn(1f, 0f);
        // alpha += 2.5/1*1 = 2.5, clamped to target 1 (screenfader.cpp:70-71).
        model.onFrameStart(2.5f);
        assertEquals(1f, model.getCurrentAlpha(), EPS);
        model.onFrameStart(0.1f); // remaining 1-2.5<0: finish.
        assertTrue(model.isEmpty());
    }

    @Test
    void zeroTimeSnapJumpsQueueAndNegativeTimeDropped() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.fadeIn(10f, 0f);
        assertEquals(1, model.queueSize());
        model.queue(0f, 0.5f, 0f);
        // Snap applies immediately (still queued behind nothing popped): alpha 0.5, queue intact.
        assertEquals(0.5f, model.getCurrentAlpha(), EPS);
        assertEquals(1, model.queueSize());
        assertEvent(recorder.events.get(0), 0.5f, true);
        model.queue(-1f, 1f, 0f);
        assertEquals(1, model.queueSize());
        model.queue(0f, 0.25f, 1f); // delay>0 so no snap; queued.
        assertEquals(2, model.queueSize());
        assertEquals(0.5f, model.getCurrentAlpha(), EPS);
    }

    @Test
    void alreadyAtTargetFinishesIgnoringDelay() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.queue(0f, 1f, 0f);
        model.fadeTo(100, 5f, 5f); // target==current==1
        // First update: startAlpha==targetAlpha finishes at once (screenfader.cpp:40-44).
        model.onFrameStart(0.1f);
        assertTrue(model.isEmpty());
    }

    @Test
    void factorScalesEffectiveAlphaAndZeroHides() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        // setFactor re-applies: eff = 1-(1-0)*0.5 = 0.5, always visible on applyAlpha path.
        model.setFactor(0.5f);
        assertEvent(recorder.events.get(0), 0.5f, true);
        assertEquals(0f, model.getCurrentAlpha(), EPS);
        // factor 1: eff = 1-(1-0)*1 = 0 but applyAlpha still reports visible=true.
        model.setFactor(1f);
        assertEvent(recorder.events.get(1), 0f, true);
        // Notify path to 0 hides: fade 1->0 in one 1s step lands eff 0 via notifyAlphaChanged.
        model.queue(0f, 1f, 0f);
        recorder.events.clear();
        model.fadeOut(1f, 0f);
        model.onFrameStart(1f); // alpha 1 - 1/1*1 = 0; eff 0 -> visible=false.
        assertEquals(0f, model.getCurrentAlpha(), EPS);
        assertEquals(1, recorder.events.size());
        assertEvent(recorder.events.get(0), 0f, false);
    }

    @Test
    void repeatRequeuesFinishedOpAtBack() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.setRepeat(true);
        model.fadeIn(1f, 0f);
        model.fadeOut(1f, 0f);
        model.onFrameStart(1f); // op1: 0 + 1/1*1 = 1.
        assertEquals(1f, model.getCurrentAlpha(), EPS);
        model.onFrameStart(0.1f); // op1 remaining<=0 finishes, requeued behind op2. Only front updates per frame.
        assertEquals(2, model.queueSize());
        model.onFrameStart(1f); // op2 starts snapshot 1: 1 - 1/1*1 = 0.
        assertEquals(0f, model.getCurrentAlpha(), EPS);
        assertEquals(2, model.queueSize());
        assertEquals(2, recorder.events.size());
        assertEvent(recorder.events.get(0), 1f, true);
        assertEvent(recorder.events.get(1), 0f, false);
    }

    @Test
    void clearEmptiesQueueAndZeroesAlpha() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.fadeIn(5f, 0f);
        model.onFrameStart(1f); // alpha += 1/5*1 = 0.2.
        assertEquals(0.2f, model.getCurrentAlpha(), EPS);
        model.clear();
        assertTrue(model.isEmpty());
        assertEquals(0f, model.getCurrentAlpha(), EPS);
        // clear() notifyAlphaChanged(0): eff 0 -> hidden event last.
        assertEvent(recorder.events.get(recorder.events.size() - 1), 0f, false);
    }

    @Test
    void fadeToPercentTargetsFraction() {
        Recorder recorder = new Recorder();
        ScreenFaderModel model = modelWith(recorder);
        model.fadeTo(50, 1f, 0f); // target 50/100=0.5; step 1/1*0.5=0.5 in one frame.
        model.onFrameStart(1f);
        assertEquals(0.5f, model.getCurrentAlpha(), EPS);
    }

    @Test
    void noListenerStillTracksState() {
        ScreenFaderModel model = new ScreenFaderModel();
        model.fadeIn(1f, 0f);
        model.onFrameStart(1f);
        assertEquals(1f, model.getCurrentAlpha(), EPS);
        model.onFrameStart(0.1f);
        assertTrue(model.isEmpty());
    }

    private static void assertEvent(Event event, float alpha, boolean visible) {
        assertEquals(alpha, event.alpha(), EPS, "effective alpha");
        assertEquals(visible, event.visible(), "visible");
    }
}
