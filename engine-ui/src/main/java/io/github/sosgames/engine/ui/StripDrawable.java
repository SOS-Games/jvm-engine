package io.github.sosgames.engine.ui;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/**
 * A texture strip that reports a wider minimum than its pixels, so the
 * scrollbar track claims the same width as its thumb.
 */
public final class StripDrawable extends TextureRegionDrawable {
    private final float minWidth;

    public StripDrawable(TextureRegion region, float minWidth) {
        super(region);
        this.minWidth = minWidth;
    }

    @Override
    public float getMinWidth() {
        return minWidth;
    }
}
