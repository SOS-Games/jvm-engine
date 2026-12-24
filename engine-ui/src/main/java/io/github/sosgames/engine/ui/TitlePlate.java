package io.github.sosgames.engine.ui;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

/**
 * Window caption plate: a centered label over the caption background
 * (MenuTextures.titlePlate()). Screens place it in the window's
 * caption row (MwWindow.captionCells), centered between expanding
 * spacers. Preferred size is the label size
 * plus 16px wide and 2px tall in total, with a 20px minimum height
 * matching the OpenMW caption strip (offset height 20:
 * files/data/mygui/openmw_windows.skin.xml:852 @ f4bec41, HB_ALL
 * size 260x20 at same file:434).
 */
public final class TitlePlate extends WidgetGroup {
    private static final float PAD_X_TOTAL = 16f;
    private static final float PAD_Y_TOTAL = 2f;
    private static final float MIN_HEIGHT = 20f;

    private final Label label;
    private final Drawable background;

    /**
     * @param plateBackground caption plate drawable, or null for no plate art
     */
    public TitlePlate(Skin skin, Drawable plateBackground) {
        background = plateBackground;
        Label.LabelStyle style = null;
        if (skin != null) {
            try {
                style = skin.get("title", Label.LabelStyle.class);
            } catch (RuntimeException missing) {
                style = null;
            }
        }
        if (style != null) {
            label = new Label("", style);
        } else {
            // Default style; with a null skin this only stays constructible,
            // callers pass the app skin (TitlePlate is unusable without a font).
            label = new Label("", skin);
        }
        label.setAlignment(Align.center);
        // The plate overlaps the window chrome (drag strip and border), so
        // it must not swallow touches meant for what lies beneath it.
        label.setTouchable(Touchable.disabled);
        setTouchable(Touchable.disabled);
        addActor(label);
    }

    public void setText(String text) {
        label.setText(text == null ? "" : text);
    }

    public String getText() {
        return label.getText().toString();
    }

    @Override
    public float getPrefWidth() {
        return label.getPrefWidth() + PAD_X_TOTAL;
    }

    @Override
    public float getPrefHeight() {
        return Math.max(MIN_HEIGHT, label.getPrefHeight() + PAD_Y_TOTAL);
    }

    @Override
    public void layout() {
        float w = Math.max(0f, getWidth() - PAD_X_TOTAL);
        float h = Math.max(0f, getHeight() - PAD_Y_TOTAL);
        label.setBounds(PAD_X_TOTAL / 2f, PAD_Y_TOTAL / 2f, w, h);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (background != null) {
            background.draw(batch, getX(), getY(), getWidth(), getHeight());
        }
        super.draw(batch, parentAlpha);
    }
}
