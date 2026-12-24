package io.github.sosgames.engine.ui;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;

/**
 * Reusable dynamic-stat bar (OpenMW MWDynamicStat): a title label,
 * a clamped progress bar, and a "cur/max" bar-text label.
 * setValue clamps the range at zero and the position at zero
 * (the bar fill additionally clamps to the range, as the MyGUI
 * ProgressBar does); the bar text always shows the raw values.
 * Bars draw from one white pixel region tinted per draw, the
 * HudScreen pattern, here as its own actor.
 */
public final class DynamicStatBar extends Table {

    private static final float BAR_HEIGHT = 14f;

    private final Label titleLabel;
    private final Label barTextLabel;
    private final Bar bar;
    private Texture ownedTexture;
    private int value;
    private int max = 1;

    /** One filled bar: dark track, coloured fill to the current fraction. */
    private final class Bar extends Actor {
        private float fraction = 0f;
        private float red = 0.78f;
        private float green = 0.16f;
        private float blue = 0.16f;

        @Override
        public void draw(Batch batch, float parentAlpha) {
            TextureRegion white = barWhite();
            if (white == null) {
                return;
            }
            float x = getX();
            float y = getY();
            float w = getWidth();
            float h = getHeight();
            float oldR = batch.getColor().r;
            float oldG = batch.getColor().g;
            float oldB = batch.getColor().b;
            float oldA = batch.getColor().a;
            batch.setColor(0f, 0f, 0f, 0.45f * parentAlpha);
            batch.draw(white, x, y, w, h);
            batch.setColor(red, green, blue, parentAlpha);
            batch.draw(white, x, y, w * fraction, h);
            batch.setColor(oldR, oldG, oldB, oldA);
        }
    }

    private TextureRegion barRegion;

    /**
     * @param white caller-owned pixel region, or null to generate
     *              a one-pixel texture this bar owns (lazily, on
     *              first draw; dispose it).
     */
    public DynamicStatBar(Skin skin, TextureRegion white) {
        super(skin);
        if (white != null) {
            barRegion = white;
            ownedTexture = null;
        } else {
            // Generated lazily on first draw so constructing the
            // bar needs no GL context. barWhite() fills these in.
            barRegion = null;
            ownedTexture = null;
        }
        titleLabel = new Label("", skin);
        barTextLabel = new Label(barText(0, 1), skin);
        bar = new Bar();
        bar.setTouchable(Touchable.disabled);
        add(titleLabel).align(Align.left).expandX();
        add(barTextLabel).align(Align.right).row();
        add(bar).colspan(2).fillX().height(BAR_HEIGHT);
        setValue(0, 1);
    }

    public DynamicStatBar(Skin skin) {
        this(skin, null);
    }

    private TextureRegion barWhite() {
        if (barRegion == null) {
            Pixmap px = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            px.setColor(1f, 1f, 1f, 1f);
            px.fill();
            ownedTexture = new Texture(px);
            px.dispose();
            barRegion = new TextureRegion(ownedTexture);
        }
        return barRegion;
    }

    /** Releases the generated pixel texture, if this bar owns one. */
    public void dispose() {
        if (ownedTexture != null) {
            ownedTexture.dispose();
        }
    }

    // OpenMW mwgui/widgets.cpp:528-532 @ f4bec41
    public void setTitle(String text) {
        titleLabel.setText(text == null ? "" : text);
    }

    public String getTitle() {
        return titleLabel.getText().toString();
    }

    // OpenMW mwgui/widgets.cpp:510-527 @ f4bec41
    public void setValue(int cur, int max) {
        value = cur;
        this.max = max;
        bar.fraction = fraction(cur, max);
        barTextLabel.setText(barText(cur, max));
    }

    public int getValue() {
        return value;
    }

    public int getMax() {
        return max;
    }

    /** Fill colour of the bar (skin choice in OpenMW; red health default here). */
    public void setFillColor(float red, float green, float blue) {
        bar.red = red;
        bar.green = green;
        bar.blue = blue;
    }

    /** Bar caption: raw current/max, exactly the OpenMW stringstream output. */
    public static String barText(int cur, int max) {
        return cur + "/" + max;
    }

    // OpenMW mwgui/widgets.cpp:517-518 @ f4bec41 (range and position clamped at zero)
    /**
     * Clamped fill fraction: range is max(0, max), position is
     * max(0, cur) capped at the range by the progress bar itself.
     */
    public static float fraction(int cur, int max) {
        int range = Math.max(0, max);
        if (range == 0) {
            return 0f;
        }
        int position = Math.min(Math.max(0, cur), range);
        return (float) position / (float) range;
    }
}
