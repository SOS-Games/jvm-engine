package io.github.sosgames.engine.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/**
 * A strip texture repeated at natural size instead of stretched:
 * the original divider is a repeating segment pattern. Tiles
 * repeat both sideways and upward, so a taller row (a thicker
 * divider) repeats the pattern instead of smearing it.
 */
public final class TiledDrawable implements Drawable {
    private final TextureRegion region;
    private final Color saved = new Color();

    public TiledDrawable(TextureRegion region) {
        this.region = region;
    }

    @Override
    public void draw(Batch batch, float x, float y, float width, float height) {
        saved.set(batch.getColor());
        float tileW = region.getRegionWidth();
        float tileH = region.getRegionHeight();
        float remainingY = height;
        float atY = y;
        while (remainingY > 0f) {
            float bandH = Math.min(tileH, remainingY);
            int bandTexels = bandH >= tileH - 0.5f
                ? region.getRegionHeight()
                : Math.max(1, Math.round(bandH));
            float remainingX = width;
            float atX = x;
            while (remainingX > 0f) {
                float drawW = Math.min(tileW, remainingX);
                int texelsW = drawW >= tileW - 0.5f
                    ? region.getRegionWidth()
                    : Math.max(1, Math.round(drawW));
                if (texelsW == region.getRegionWidth() && bandTexels == region.getRegionHeight()) {
                    batch.draw(region, atX, atY, tileW, bandH);
                } else {
                    TextureRegion part = new TextureRegion(region, 0, 0, texelsW, bandTexels);
                    batch.draw(part, atX, atY, drawW, bandH);
                }
                atX += drawW;
                remainingX -= drawW;
            }
            atY += bandH;
            remainingY -= bandH;
        }
        batch.setColor(saved);
    }

    @Override
    public float getLeftWidth() {
        return 0f;
    }

    @Override
    public float getRightWidth() {
        return 0f;
    }

    @Override
    public float getTopHeight() {
        return 0f;
    }

    @Override
    public float getBottomHeight() {
        return 0f;
    }

    @Override
    public void setLeftWidth(float leftWidth) {
    }

    @Override
    public void setRightWidth(float rightWidth) {
    }

    @Override
    public void setTopHeight(float topHeight) {
    }

    @Override
    public void setBottomHeight(float bottomHeight) {
    }

    @Override
    public void setMinWidth(float minWidth) {
    }

    @Override
    public void setMinHeight(float minHeight) {
    }

    @Override
    public float getMinWidth() {
        return region.getRegionWidth();
    }

    @Override
    public float getMinHeight() {
        return region.getRegionHeight();
    }
}
