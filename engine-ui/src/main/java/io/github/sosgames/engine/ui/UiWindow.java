package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.FrameDrawable;

import io.github.sosgames.engine.ui.UiScale;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

/**
 * The one recipe for building a tracked Morrowind window, so new
 * windows cannot repeat the layout traps the early windows hit:
 * tables center their content block by default (leftover space
 * shifts every child right/down), pack-sized windows overflow
 * small stages, and the double border (outer panel ring plus the
 * thin inner ring whose top edge forms the title strip) was
 * hand-built differently in each window.
 *
 * <p>A {@link Frame} is the outer window table with the panel
 * background, stacked in three rows with nothing overlapping:
 * the panel's own top border (the outer border), an optional
 * caption row carrying the centered title plate and the pin
 * button at the right ({@link #captionCells}), the top bar's
 * bottom edge strip (same art as the panel top border), and
 * the body table. The bottom bar is one strip, the same art
 * as the top top strip (see FrameDrawable's bottom-uses-top
 * mode, enabled on menu panels). This mirrors OpenMW's
 * MW_Window skin (caption child between window frame and
 * client area).
 *
 * <p>Sizing policy: outer windows and containers always pack
 * to their contents (see {@link #packFit} and
 * {@link #clampPosition}); exact pixel sizes belong only to
 * leaf elements with nothing inside that could stretch them
 * (buttons, bars, icons, the map canvas). Tracked-window
 * fraction rects ({@link UiScale#fractionRect}) survive only
 * as position anchors and OpenMW minimum-size floors, never
 * as the outer size, so windows cannot be crushed or pushed
 * off stage by a mismatched rect.
 */
public final class UiWindow {

    /** Caption row height (design px): openmw_windows.skin.xml:852
     *  @ f4bec41 (WindowCaption offset height 20). */
    public static final float CAPTION_H = 20f;

    /**
     * Outer window table, inner body table, body's cell in it,
     * and the caption row table plus its cell (both null when
     * the frame was built without caption art).
     */
    public record Frame(Table window, Table body, Cell<?> bodyCell,
                        Table caption, Cell<?> captionCell) {
    }

    private UiWindow() {
    }

    /**
     * Window table for hand-built frames (screens that cannot use
     * {@link #frame}, e.g. MapScreen): the same table {@link #frame}
     * builds, with the border-hit policy below.
     */
    public static Table windowTable(Skin skin) {
        return new FrameTable(skin);
    }

    /**
     * Table whose {@link #hit} returns the window itself for points
     * in the MW_Window border zones ({@link WindowChrome#zoneAt}:
     * outer 8px edges, 14px corner reach) that no descendant
     * covers. Upstream's skin carries Action widgets over both
     * border rings (openmw_windows.skin.xml:466-535 @ f4bec41), but
     * a libGDX Table defaults to childrenOnly, so an uncovered
     * strip (the outer panel ring, the left edge) never reaches
     * window listeners (border resize/hover attached by callers).
     * Covered points still hit the child first (super.hit), and
     * uncovered interior points still miss, so pass-through below
     * the window is unchanged outside the borders.
     */
    private static final class FrameTable extends Table {
        FrameTable(Skin skin) {
            super();
            if (skin != null) {
                setSkin(skin);
            }
        }

        @Override
        public Actor hit(float x, float y, boolean touchable) {
            Actor hit = super.hit(x, y, touchable);
            if (hit == null && touchable && isVisible()
                    && getTouchable() != Touchable.disabled
                    && WindowChrome.zoneAt(x, y, getWidth(), getHeight()) != WindowChrome.Edge.NONE) {
                return this;
            }
            return hit;
        }
    }

    /** A table aligned top-left, never the libGDX default center. */
    public static Table tl() {
        Table table = new Table();
        table.align(Align.topLeft);
        return table;
    }

    /** Skin-backed {@link #tl()}. */
    public static Table tl(Skin skin) {
        if (skin == null) {
            return tl();
        }
        Table table = new Table(skin);
        table.align(Align.topLeft);
        return table;
    }

    /**
     * Window frame without a caption row: panel background on
     * the window, thin inner border on the body, body as the
     * window's top-left cell. Either drawable may be null
     * (artless windows in tests). Callers configure
     * {@code bodyCell} (width/height/expand) and add content
     * rows to {@code body}.
     */
    public static Frame frame(Skin skin, Drawable background, Drawable thinBorder) {
        return frame(skin, background, thinBorder, null, false);
    }

    /**
     * Window frame with a caption row between the panel's top
     * border and the body: the caption table (background
     * {@code captionBackground}, {@link #CAPTION_H} tall,
     * full width) is the window's first row, the body its
     * second. Fill the caption row with {@link #captionCells}.
     */
    public static Frame frame(Skin skin, Drawable background, Drawable thinBorder,
                              Drawable captionBackground) {
        return frame(skin, background, thinBorder, captionBackground, true);
    }

    private static Frame frame(Skin skin, Drawable background, Drawable thinBorder,
                               Drawable captionBackground, boolean withCaption) {
        // Border-hit policy lives in FrameTable.hit (see windowTable).
        Table window = new FrameTable(skin);
        window.setBackground(background);
        // The window table itself must not center its block either:
        // with a bare body cell the leftover width would push the
        // body right by half the slack (the original margin bug).
        window.align(Align.topLeft);
        Table caption = null;
        Cell<?> captionCell = null;
        // Top bar bottom edge strip: same art and thickness as
        // the top top strip (the panel's top border), closing the
        // three-strip top bar (top border / thick caption / this
        // strip) before the body. It rides at the bottom of the
        // caption row's background (drawn with the caption, above
        // the body) so the row is CAPTION_H + stripH tall.
        float stripH = 0f;
        Drawable stripArt = null;
        if (withCaption && background instanceof FrameDrawable panelFrame) {
            stripArt = panelFrame.topStrip();
            if (stripArt != null) {
                stripH = panelFrame.topStripHeight();
            }
        }
        if (withCaption) {
            caption = tl(skin);
            // No table padding: the plate (CAPTION_H tall) must
            // fit the row exactly, not poke into the borders.
            caption.pad(0f);
            Drawable captionBg = stripH > 0f
                ? new CaptionStripDrawable(captionBackground, stripArt, stripH)
                : captionBackground;
            caption.setBackground(captionBg);
            captionCell = window.add(caption).fillX().height(CAPTION_H + stripH)
                .align(Align.topLeft);
            window.row();
        }
        Table body = tl(skin);
        if (thinBorder != null) {
            body.setBackground(thinBorder);
        }
        Cell<?> bodyCell = window.add(body).align(Align.topLeft);
        return new Frame(window, body, bodyCell, caption, captionCell);
    }

    /**
     * Caption row background: the caption art over the upper
     * part, the top bar's bottom edge strip along the bottom.
     * Metrics delegate to the caption art (the strip adds no
     * insets of its own).
     */
    private static final class CaptionStripDrawable implements Drawable {
        private final Drawable art;
        private final Drawable strip;
        private final float stripH;

        CaptionStripDrawable(Drawable art, Drawable strip, float stripH) {
            this.art = art;
            this.strip = strip;
            this.stripH = stripH;
        }

        @Override
        public void draw(Batch batch, float x, float y, float width, float height) {
            if (art != null) {
                art.draw(batch, x, y + stripH, width, height - stripH);
            }
            strip.draw(batch, x, y, width, stripH);
        }


        @Override public float getLeftWidth() { return art == null ? 0f : art.getLeftWidth(); }
        @Override public float getRightWidth() { return art == null ? 0f : art.getRightWidth(); }
        @Override public float getTopHeight() { return art == null ? 0f : art.getTopHeight(); }
        @Override public float getBottomHeight() { return art == null ? 0f : art.getBottomHeight(); }
        @Override public float getMinWidth() { return art == null ? 0f : art.getMinWidth(); }
        @Override public float getMinHeight() { return art == null ? stripH : art.getMinHeight(); }
        @Override public void setLeftWidth(float leftWidth) { if (art != null) art.setLeftWidth(leftWidth); }
        @Override public void setRightWidth(float rightWidth) { if (art != null) art.setRightWidth(rightWidth); }
        @Override public void setTopHeight(float topHeight) { if (art != null) art.setTopHeight(topHeight); }
        @Override public void setBottomHeight(float bottomHeight) { if (art != null) art.setBottomHeight(bottomHeight); }
        @Override public void setMinWidth(float minWidth) { if (art != null) art.setMinWidth(minWidth); }
        @Override public void setMinHeight(float minHeight) { if (art != null) art.setMinHeight(minHeight); }
    }

    /**
     * Fill a caption row: expanding spacers either side of the
     * centered plate; the pin button (nullable) rides the right
     * spacer, right-aligned, without shifting the center. The
     * row grows to the plate's preferred height when it
     * exceeds {@link #CAPTION_H} (larger fonts).
     */
    public static void captionCells(Table caption, Cell<?> captionCell,
                                    Actor center, Actor pin) {
        if (caption == null) {
            return;
        }
        caption.add().expandX();
        if (center != null) {
            caption.add(center);
        }
        Cell<?> rightCell = caption.add(pin != null ? pin : new Actor())
            .expandX().align(Align.right);
        // Pin art reports no minimum size (FrameDrawable), so a
        // bare cell collapses it to 0 width; pin its built size.
        if (pin != null && pin.getWidth() > 0f && pin.getHeight() > 0f) {
            rightCell.size(pin.getWidth(), pin.getHeight());
        }
        if (captionCell != null && center instanceof com.badlogic.gdx.scenes.scene2d.ui.Widget widget) {
            captionCell.height(Math.max(CAPTION_H, widget.getPrefHeight()));
        }
    }

    /**
     * Grow a fraction rect ({@code {x, yBottom, w, h}} from
     * {@link UiScale#fractionRect}) to at least the minimum design
     * size, capped by the stage, then clamp the position back
     * on-stage. Mutates and returns the rect. This is the exact
     * sequence the tracked windows used by hand (ContainerWindow
     * onResize); below the minimum the window fills the stage
     * instead of crushing its rows.
     */
    public static float[] growToMin(float[] rect, float stageW, float stageH, float minW, float minH) {
        rect[2] = Math.min(stageW, Math.max(rect[2], minW));
        rect[3] = Math.min(stageH, Math.max(rect[3], minH));
        rect[0] = Math.max(0f, Math.min(rect[0], stageW - rect[2]));
        rect[1] = Math.max(0f, Math.min(rect[1], stageH - rect[3]));
        return rect;
    }

    /**
     * Pack a window to its contents and shrink it to the stage
     * if its packed size exceeds it. Content wider/taller than
     * the stage still overflows its frame; this only guarantees
     * the window rect itself fits, so positioning can clamp it
     * whole.
     */
    public static void packFit(Table window, float stageW, float stageH) {
        packFit(window, stageW, stageH, 0f, 0f);
    }

    /**
     * Pack to contents, floored at the given minimum size
     * (capped by the stage) and capped at the stage. The floor
     * is how OpenMW MinSize design sizes survive: below the
     * packed size the window grows to the floor and expanding
     * cells (scroll views) take the slack; above it the window
     * is exactly as big as its contents.
     */
    public static void packFit(Table window, float stageW, float stageH,
                               float minW, float minH) {
        window.pack();
        float w = Math.min(Math.max(0f, stageW),
            Math.max(window.getWidth(), Math.min(minW, Math.max(0f, stageW))));
        float h = Math.min(Math.max(0f, stageH),
            Math.max(window.getHeight(), Math.min(minH, Math.max(0f, stageH))));
        if (w != window.getWidth() || h != window.getHeight()) {
            window.setSize(w, h);
        }
        // Leave child bounds consistent with the final size
        // today, not next frame: callers read actor rects right
        // after onResize (title plates, pane splits, tests).
        window.invalidateHierarchy();
        window.validate();
    }

    /** Clamp an actor's position so its rect stays inside the stage. */
    public static void clampPosition(Actor actor, float stageW, float stageH) {
        actor.setPosition(
            WindowChrome.clampX(actor.getX(), actor.getWidth(), stageW),
            WindowChrome.clampY(actor.getY(), actor.getHeight(), stageH));
    }
}
