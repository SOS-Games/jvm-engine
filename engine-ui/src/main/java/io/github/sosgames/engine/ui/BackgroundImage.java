package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.AspectFit;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/**
 * Fullscreen background image with aspect-fit black bars
 * (OpenMW BackgroundImage). Stretch mode draws the image over
 * the whole actor. Non-stretch mode draws a black backdrop and
 * fits the image inside it: fixed-ratio pins the aspect to 4:3,
 * otherwise aspect 0 (full area). Resizing re-fits the child,
 * the setSize/setCoord adjustSize hooks of OpenMW. Usable
 * directly as a UiScreen root; size it to the stage.
 */
public final class BackgroundImage extends Group {

    private final Image backdrop;
    private final Image child;
    private Texture blackTexture;
    private double aspect;
    private boolean stretch = true;

    public BackgroundImage() {
        setTouchable(Touchable.disabled);
        // Black texture builds lazily on first non-stretch show,
        // so constructing this actor needs no GL context.
        backdrop = new Image();
        backdrop.setTouchable(Touchable.disabled);
        child = new Image();
        child.setTouchable(Touchable.disabled);
        addActor(backdrop);
        addActor(child);
    }

    /** Releases the generated black pixel texture, if built. */
    public void dispose() {
        if (blackTexture != null) {
            blackTexture.dispose();
        }
    }

    private void ensureBackdrop() {
        if (blackTexture == null) {
            Pixmap px = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            px.setColor(0f, 0f, 0f, 1f);
            px.fill();
            blackTexture = new Texture(px);
            px.dispose();
            backdrop.setDrawable(new TextureRegionDrawable(new TextureRegion(blackTexture)));
        }
    }

    // OpenMW mwgui/backgroundimage.cpp:8-35 @ f4bec41
    /**
     * Shows an image. Stretch fills the actor; non-stretch puts
     * it over black, letterboxed to 4:3 when fixedRatio is set
     * (aspect 0 = full area otherwise). A null region clears.
     */
    public void setBackgroundImage(TextureRegion region, boolean fixedRatio, boolean stretch) {
        this.stretch = stretch;
        if (region == null) {
            child.setDrawable(null);
            backdrop.setVisible(false);
            return;
        }
        child.setDrawable(new TextureRegionDrawable(region));
        if (stretch) {
            aspect = 0;
            backdrop.setVisible(false);
        } else {
            aspect = fixedRatio ? 4.0 / 3.0 : 0;
            ensureBackdrop();
            backdrop.setVisible(true);
        }
        adjustSize();
    }

    // OpenMW mwgui/backgroundimage.hpp:27 @ f4bec41 (defaults fixedRatio=true, stretch=true)
    public void setBackgroundImage(TextureRegion region) {
        setBackgroundImage(region, true, true);
    }

    public double getAspect() {
        return aspect;
    }

    public boolean isStretch() {
        return stretch;
    }

    /** The fitted image child, for integrator inspection. */
    public Image getChild() {
        return child;
    }

    // OpenMW mwgui/backgroundimage.cpp:37-49 @ f4bec41
    /** Re-fits backdrop and child to the current size via AspectFit. */
    public void adjustSize() {
        float w = getWidth();
        float h = getHeight();
        backdrop.setPosition(0f, 0f);
        backdrop.setSize(w, h);
        float[] fit = AspectFit.fit(w, h, aspect);
        child.setPosition(fit[0], fit[1]);
        child.setSize(fit[2], fit[3]);
    }

    // OpenMW mwgui/backgroundimage.cpp:51-55 @ f4bec41
    @Override
    public void setSize(float width, float height) {
        super.setSize(width, height);
        adjustSize();
    }

    // Table layout uses setBounds -> sizeChanged, never setSize (see ItemView).
    @Override
    protected void sizeChanged() {
        adjustSize();
    }

    @Override
    public void setWidth(float width) {
        super.setWidth(width);
        adjustSize();
    }

    @Override
    public void setHeight(float height) {
        super.setHeight(height);
        adjustSize();
    }

    // OpenMW mwgui/backgroundimage.cpp:57-61 @ f4bec41 (coord change also re-fits)
    @Override
    public void setPosition(float x, float y) {
        super.setPosition(x, y);
        adjustSize();
    }

    /** Cover the whole stage (integrator resize hook). */
    public void onResize(float stageWidth, float stageHeight) {
        setPosition(0f, 0f);
        setSize(stageWidth, stageHeight);
    }
}
