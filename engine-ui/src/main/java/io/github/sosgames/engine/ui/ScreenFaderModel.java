package io.github.sosgames.engine.ui;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Pure screen-fade queue: the FadeOp timing model and the
 * ScreenFader queue, with alpha emitted to a listener instead
 * of a widget. Current alpha 1 is fully faded (black overlay
 * opaque at factor 1), 0 is clear, matching OpenMW. The
 * listener receives (effectiveAlpha, visible): effective alpha
 * is 1 - (1 - current) * factor; visible is false only when a
 * notifyAlphaChanged lands exactly on effective 0. A null
 * listener still tracks state (headless model).
 */
public final class ScreenFaderModel {

    /** Receives effective alpha changes. Visible mirrors ScreenFader widget visibility. */
    public interface Listener {
        void onAlphaChanged(float effectiveAlpha, boolean visible);
    }

    // OpenMW mwgui/screenfader.cpp:9-83 @ f4bec41
    /** One queued fade operation (FadeOp). */
    public static final class FadeOp {
        private final ScreenFaderModel fader;
        private float remainingTime;
        private final float targetTime;
        private final float targetAlpha;
        private float startAlpha;
        private final float delay;
        private boolean running;

        public FadeOp(ScreenFaderModel fader, float time, float targetAlpha, float delay) {
            this.fader = fader;
            this.remainingTime = time + delay;
            this.targetTime = time;
            this.targetAlpha = targetAlpha;
            this.startAlpha = 0f;
            this.delay = delay;
            this.running = false;
        }

        public boolean isRunning() {
            return running;
        }

        public void start() {
            if (running) {
                return;
            }
            remainingTime = targetTime + delay;
            startAlpha = fader.getCurrentAlpha();
            running = true;
        }

        public void update(float dt) {
            if (!running) {
                return;
            }
            if (startAlpha == targetAlpha) {
                finish();
                return;
            }
            if (remainingTime <= 0) {
                fader.notifyAlphaChanged(targetAlpha);
                finish();
                return;
            }
            if (remainingTime > targetTime) {
                remainingTime -= dt;
                return;
            }
            float currentAlpha = fader.getCurrentAlpha();
            if (startAlpha > targetAlpha) {
                currentAlpha -= dt / targetTime * (startAlpha - targetAlpha);
                if (currentAlpha < targetAlpha) {
                    currentAlpha = targetAlpha;
                }
            } else {
                currentAlpha += dt / targetTime * (targetAlpha - startAlpha);
                if (currentAlpha > targetAlpha) {
                    currentAlpha = targetAlpha;
                }
            }
            fader.notifyAlphaChanged(currentAlpha);
            remainingTime -= dt;
        }

        public void finish() {
            running = false;
            fader.notifyOperationFinished();
        }
    }

    private final Deque<FadeOp> queue = new ArrayDeque<>();
    private float currentAlpha = 0f;
    private float factor = 1f;
    private boolean repeat = false;
    private Listener listener;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    // OpenMW mwgui/screenfader.cpp:118-126 @ f4bec41
    /** Starts (if needed) and updates only the front operation; a finished front yields to the next op next frame. */
    public void onFrameStart(float dt) {
        if (!queue.isEmpty()) {
            if (!queue.peekFirst().isRunning()) {
                queue.peekFirst().start();
            }
            queue.peekFirst().update(dt);
        }
    }

    // OpenMW mwgui/screenfader.cpp:128-132 @ f4bec41
    private void applyAlpha() {
        emit(effectiveAlpha(), true);
    }

    private float effectiveAlpha() {
        return 1f - ((1f - currentAlpha) * factor);
    }

    private void emit(float effectiveAlpha, boolean visible) {
        if (listener != null) {
            listener.onAlphaChanged(effectiveAlpha, visible);
        }
    }

    // OpenMW mwgui/screenfader.cpp:134-137 @ f4bec41
    public void fadeIn(float time, float delay) {
        queue(time, 1f, delay);
    }

    // OpenMW mwgui/screenfader.cpp:139-142 @ f4bec41
    public void fadeOut(float time, float delay) {
        queue(time, 0f, delay);
    }

    // OpenMW mwgui/screenfader.cpp:144-147 @ f4bec41
    public void fadeTo(int percent, float time, float delay) {
        queue(time, percent / 100f, delay);
    }

    // OpenMW mwgui/screenfader.cpp:149-153 @ f4bec41
    public void clear() {
        clearQueue();
        notifyAlphaChanged(0f);
    }

    // OpenMW mwgui/screenfader.cpp:155-159 @ f4bec41
    public void setFactor(float factor) {
        this.factor = factor;
        applyAlpha();
    }

    // OpenMW mwgui/screenfader.cpp:161-164 @ f4bec41
    public void setRepeat(boolean repeat) {
        this.repeat = repeat;
    }

    // OpenMW mwgui/screenfader.cpp:166-179 @ f4bec41
    /** Negative time is dropped; zero time with zero delay snaps alpha immediately, ahead of the queue. */
    public void queue(float time, float targetAlpha, float delay) {
        if (time < 0f) {
            return;
        }
        if (time == 0f && delay == 0f) {
            currentAlpha = targetAlpha;
            applyAlpha();
            return;
        }
        queue.addLast(new FadeOp(this, time, targetAlpha, delay));
    }

    // OpenMW mwgui/screenfader.cpp:181-184 @ f4bec41
    public boolean isEmpty() {
        return queue.isEmpty();
    }

    // OpenMW mwgui/screenfader.cpp:186-189 @ f4bec41
    public void clearQueue() {
        queue.clear();
    }

    // OpenMW mwgui/screenfader.cpp:191-202 @ f4bec41
    public void notifyAlphaChanged(float alpha) {
        if (currentAlpha == alpha) {
            return;
        }
        currentAlpha = alpha;
        if (1f - ((1f - currentAlpha) * factor) == 0f) {
            emit(effectiveAlpha(), false);
        } else {
            applyAlpha();
        }
    }

    // OpenMW mwgui/screenfader.cpp:204-211 @ f4bec41
    /** Pops the front op; in repeat mode requeues it at the back. Empty queue is a no-op here (C++ front() on empty is UB). */
    public void notifyOperationFinished() {
        if (queue.isEmpty()) {
            return;
        }
        FadeOp op = queue.pollFirst();
        if (repeat) {
            queue.addLast(op);
        }
    }

    // OpenMW mwgui/screenfader.cpp:213-216 @ f4bec41
    public float getCurrentAlpha() {
        return currentAlpha;
    }

    /** Java-only queue depth accessor for tests and the integrator's actor. */
    public int queueSize() {
        return queue.size();
    }
}
