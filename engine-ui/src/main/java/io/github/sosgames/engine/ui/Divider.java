package io.github.sosgames.engine.ui;

import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/**
 * A horizontal rule row: the menu_divider strip at a set
 * thickness. OpenMW's MyGUI windows have no separator widget
 * (their visible lines are box borders and the window ring);
 * this is the vanilla-texture equivalent we draw as the first
 * row under a window's inner ring. The default thickness is
 * the strip's natural height. A larger thickness tiles the
 * strip vertically instead of stretching it (see
 * {@link TiledDrawable}).
 */
public final class Divider extends Image {
    private final float thickness;

    /** Natural-height divider (the strip texture's own height). */
    public Divider(Drawable drawable) {
        this(drawable, drawable == null ? 2f : Math.max(1f, drawable.getMinHeight()));
    }

    /** Divider at an explicit design-pixel thickness. */
    public Divider(Drawable drawable, float thickness) {
        super(drawable);
        this.thickness = Math.max(1f, thickness);
    }

    @Override
    public float getMinHeight() {
        return thickness;
    }

    @Override
    public float getPrefHeight() {
        return thickness;
    }
}
