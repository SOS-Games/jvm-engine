package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.ScreenFaderModel;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/**
 * Fullscreen fade overlay actor over {@link ScreenFaderModel}: the
 * model owns the FadeOp queue and emits effective alpha; this
 * actor draws the supplied image (a black texture in OpenMW,
 * texCoordOverride selecting its region) tinted black at that
 * alpha, and hides exactly when the model reports effective
 * alpha zero through notifyAlphaChanged. The integrator calls
 * {@link #onFrameStart(float)} once per frame and sizes the actor
 * to the stage. It never takes touches.
 */
public final class ScreenFader extends Actor implements ScreenFaderModel.Listener {

    private final ScreenFaderModel model = new ScreenFaderModel();
    private final Drawable image;
    private float effectiveAlpha;

    // OpenMW mwgui/screenfader.cpp:85-104 @ f4bec41 (texture + coord supplied as Drawable)
    public ScreenFader(Drawable image) {
        this.image = image;
        model.setListener(this);
        setTouchable(Touchable.disabled);
        setVisible(false);
    }

    public ScreenFader() {
        this(null);
    }

    public ScreenFaderModel getModel() {
        return model;
    }

    /** Effective (factor-scaled) alpha currently drawn, 0..1. */
    public float getEffectiveAlpha() {
        return effectiveAlpha;
    }

    // OpenMW mwgui/screenfader.cpp:128-132 @ f4bec41 (via model listener)
    @Override
    public void onAlphaChanged(float effectiveAlpha, boolean visible) {
        this.effectiveAlpha = effectiveAlpha;
        setVisible(visible);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (image == null || effectiveAlpha <= 0f) {
            return;
        }
        float oldR = batch.getColor().r;
        float oldG = batch.getColor().g;
        float oldB = batch.getColor().b;
        float oldA = batch.getColor().a;
        batch.setColor(0f, 0f, 0f, effectiveAlpha * parentAlpha);
        image.draw(batch, getX(), getY(), getWidth(), getHeight());
        batch.setColor(oldR, oldG, oldB, oldA);
    }

    /** Stretch over the whole stage (integrator resize hook). */
    public void onResize(float stageWidth, float stageHeight) {
        setPosition(0f, 0f);
        setSize(stageWidth, stageHeight);
    }

    // OpenMW mwgui/screenfader.cpp:118-126 @ f4bec41
    public void onFrameStart(float dt) {
        model.onFrameStart(dt);
    }

    // OpenMW mwgui/screenfader.cpp:134-137 @ f4bec41
    public void fadeIn(float time, float delay) {
        model.fadeIn(time, delay);
    }

    public void fadeIn(float time) {
        model.fadeIn(time, 0f);
    }

    // OpenMW mwgui/screenfader.cpp:139-142 @ f4bec41
    public void fadeOut(float time, float delay) {
        model.fadeOut(time, delay);
    }

    public void fadeOut(float time) {
        model.fadeOut(time, 0f);
    }

    // OpenMW mwgui/screenfader.cpp:144-147 @ f4bec41
    public void fadeTo(int percent, float time, float delay) {
        model.fadeTo(percent, time, delay);
    }

    public void fadeTo(int percent, float time) {
        model.fadeTo(percent, time, 0f);
    }

    // OpenMW mwgui/screenfader.cpp:149-153 @ f4bec41
    public void clear() {
        model.clear();
    }

    // OpenMW mwgui/screenfader.cpp:155-159 @ f4bec41
    public void setFactor(float factor) {
        model.setFactor(factor);
    }

    // OpenMW mwgui/screenfader.cpp:161-164 @ f4bec41
    public void setRepeat(boolean repeat) {
        model.setRepeat(repeat);
    }

    // OpenMW mwgui/screenfader.cpp:166-179 @ f4bec41
    public void queue(float time, float targetAlpha, float delay) {
        model.queue(time, targetAlpha, delay);
    }

    // OpenMW mwgui/screenfader.cpp:181-184 @ f4bec41
    public boolean isEmpty() {
        return model.isEmpty();
    }

    // OpenMW mwgui/screenfader.cpp:186-189 @ f4bec41
    public void clearQueue() {
        model.clearQueue();
    }

    // OpenMW mwgui/screenfader.cpp:191-202 @ f4bec41
    public void notifyAlphaChanged(float alpha) {
        model.notifyAlphaChanged(alpha);
    }

    // OpenMW mwgui/screenfader.cpp:204-211 @ f4bec41
    public void notifyOperationFinished() {
        model.notifyOperationFinished();
    }

    // OpenMW mwgui/screenfader.cpp:213-216 @ f4bec41
    public float getCurrentAlpha() {
        return model.getCurrentAlpha();
    }
}
