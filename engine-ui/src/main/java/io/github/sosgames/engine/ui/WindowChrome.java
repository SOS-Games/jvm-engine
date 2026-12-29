package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.UiScale;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;

import io.github.sosgames.engine.core.WindowRect;

import java.util.Objects;

/**
 * Title-bar drag for tracked windows, ported from OpenMW @ f4bec41.
 *
 * <p>Upstream has no drag handler in {@code mwgui/windowbase.cpp}:
 * title dragging is MyGUI {@code Window}-widget behavior (inferred;
 * no handler body exists to port). The two ported pieces around it
 * are {@code WindowBase::clampWindowCoordinates}
 * ({@code mwgui/windowbase.cpp:107-133}), applied on every coord
 * change, and {@code WindowManager::onWindowChangeCoord}
 * ({@code mwgui/windowmanagerimp.cpp:1962-1986}), which clamps,
 * writes the regular-rect fractions, then clears the maximized
 * flag. This class mirrors that order: drag moves live with
 * clamping, release clamps again and persists through
 * {@link RectStore#save} (which writes fractions
 * and clears maximized, :1980-1985 semantics).
 *
 * <p>Shift-double-click maximize
 * ({@code windowbase.cpp:65-69}: shift pressed ->
 * {@code toggleMaximized}) is not part of the drag listener; it is
 * already ported as the shift-double-click half
 * of {@link WindowMaximizeGesture} for the parent to wire.
 *
 * <p>Coordinates: scene2d is y-up, MyGUI fractions are y-down from
 * the top. {@link UiScale#fractionRect} converts fractions to
 * bottom-origin pixels; {@link #toFractions} is its inverse (the
 * y fraction flips, x/w/h divide directly, :1980-1983).
 * {@code window} must sit directly under a stage-sized root at
 * the stage origin (the seated screens' {@code onResize}
 * placement), so stage pointer coords and window-parent coords
 * coincide. The min-size early return (:114-116) has no analog
 * here: Java windows are sized by {@code fractionRect}, which
 * already clamps w/h inside the view.
 *
 * <p>Edge resize mirrors the {@code MW_Window} skin
 * ({@code openmw_windows.skin.xml @ f4bec41}): outer border
 * {@code Action} widgets are 4px (:466-477) with an inner ring at
 * inset 4 (:524-535), so both rings span the outer 8px
 * ({@link #EDGE_ZONE}); corner widgets are 4x4 with expanded
 * 10px strips (:480-521), so corner zones reach 14px along an
 * edge ({@link #CORNER_ZONE}). Their {@code Pointer} properties
 * (TB_T/TB_B vresize :251,:271, TB_L hresize :261,:281, corners
 * dresize/dresize2 :292-367) are the hover cursor source and
 * MyGUI's Window widget resizes when they are dragged (inferred;
 * no handler body exists upstream, as with title dragging).
 * {@link #zoneAt} encodes that hit map engine-side; the caller
 * maps zones to cursors and applies proposed rects, so the
 * engine never depends on game cursor assets. The skin's
 * {@code MinSize 64 64} (:460) stays caller policy: the resize
 * listener takes caller min-size suppliers.
 */
public final class WindowChrome {

    private WindowChrome() {
    }

    /** Stage-size supplier (Java has no FloatSupplier in java.util.function). */
    @FunctionalInterface
    public interface FloatSupplier {
        float getAsFloat();
    }

    // OpenMW mwgui/windowbase.cpp:107-133 @ f4bec41 (x-axis half:
    // left = max(0, left) :118, width clamped to [0, view] :120,
    // left adjusted when left+width overflows :122-123). The
    // min-size early return :114-116 is excluded (see class doc).
    // A non-positive view width is a Java guard (upstream view
    // size is always positive) and pins the window at 0.
    public static float clampX(float x, float w, float viewW) {
        if (viewW <= 0f) {
            return 0f;
        }
        float left = Math.max(0f, x);
        float width = Math.max(0f, Math.min(viewW, w));
        if (left + width > viewW) {
            left = viewW - width;
        }
        return left;
    }

    // OpenMW mwgui/windowbase.cpp:107-133 @ f4bec41 (y-axis half:
    // top = max(0, top) :119, height clamped to [0, view] :121,
    // top adjusted when top+height overflows :125-126). The
    // adjustment is symmetric, so it reads unchanged on the
    // bottom-origin y. Same guards as clampX.
    public static float clampY(float y, float h, float viewH) {
        if (viewH <= 0f) {
            return 0f;
        }
        float top = Math.max(0f, y);
        float height = Math.max(0f, Math.min(viewH, h));
        if (top + height > viewH) {
            top = viewH - height;
        }
        return top;
    }

    // OpenMW windowmanagerimp.cpp:1980-1983 @ f4bec41 (regular
    // fractions = position/size over view size), inverted through
    // UiScale.fractionRect for scene2d bottom-origin pixels:
    // fractionY = (viewH - py - ph) / viewH. A non-positive view
    // throws (Java guard; upstream view size is positive).
    public static WindowRect toFractions(
            float px, float py, float pw, float ph, float viewW, float viewH) {
        if (viewW <= 0f || viewH <= 0f) {
            throw new IllegalArgumentException(
                    "view size must be positive: " + viewW + "x" + viewH);
        }
        return new WindowRect(
                px / viewW,
                (viewH - py - ph) / viewH,
                pw / viewW,
                ph / viewH);
    }

    /** Border strip depth in px: outer 4px ring + inner ring at inset 4. */
    public static final float EDGE_ZONE = 8f;

    /** Title-bar drag strip depth in px (top border + caption row). */
    public static final float TITLE_DRAG_STRIP = 28f;

    /** Corner reach in px along an edge: 4px corner + 10px expanded strip. */
    public static final float CORNER_ZONE = 14f;

    /** Window border zone under the pointer (scene2d coords, y up). */
    public enum Edge {
        NONE, LEFT, RIGHT, TOP, BOTTOM,
        TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
    }

    /**
     * MW_Window border hit map in window-local scene2d coords
     * (origin bottom-left, y up), mirroring the skin geometry in
     * the class doc: straight edges span the outer 8px, corners
     * reach 14px along an edge while in an edge strip (the
     * diagonal notch inside both reaches but neither strip is
     * NONE, as upstream). Returns NONE outside the zones, outside
     * the window, and for degenerate sizes. Pure. For windows
     * narrower than two zones the left/top zone wins, matching
     * the corner-first order. Callers map zones to cursors.
     */
    public static Edge zoneAt(float localX, float localY, float width, float height) {
        if (width <= 0f || height <= 0f
                || localX < 0f || localX > width || localY < 0f || localY > height) {
            return Edge.NONE;
        }
        boolean nearLeft = localX < EDGE_ZONE;
        boolean nearRight = localX > width - EDGE_ZONE;
        boolean nearBottom = localY < EDGE_ZONE;
        boolean nearTop = localY > height - EDGE_ZONE;
        boolean cornerLeft = localX < CORNER_ZONE;
        boolean cornerRight = localX > width - CORNER_ZONE;
        boolean cornerBottom = localY < CORNER_ZONE;
        boolean cornerTop = localY > height - CORNER_ZONE;
        if ((nearTop && cornerLeft) || (nearLeft && cornerTop)) {
            return Edge.TOP_LEFT;
        }
        if ((nearTop && cornerRight) || (nearRight && cornerTop)) {
            return Edge.TOP_RIGHT;
        }
        if ((nearBottom && cornerLeft) || (nearLeft && cornerBottom)) {
            return Edge.BOTTOM_LEFT;
        }
        if ((nearBottom && cornerRight) || (nearRight && cornerBottom)) {
            return Edge.BOTTOM_RIGHT;
        }
        if (nearLeft) {
            return Edge.LEFT;
        }
        if (nearRight) {
            return Edge.RIGHT;
        }
        if (nearTop) {
            return Edge.TOP;
        }
        if (nearBottom) {
            return Edge.BOTTOM;
        }
        return Edge.NONE;
    }

    private static boolean movesLeft(Edge zone) {
        return zone == Edge.LEFT || zone == Edge.TOP_LEFT || zone == Edge.BOTTOM_LEFT;
    }

    private static boolean movesRight(Edge zone) {
        return zone == Edge.RIGHT || zone == Edge.TOP_RIGHT || zone == Edge.BOTTOM_RIGHT;
    }

    private static boolean movesTop(Edge zone) {
        return zone == Edge.TOP || zone == Edge.TOP_LEFT || zone == Edge.TOP_RIGHT;
    }

    private static boolean movesBottom(Edge zone) {
        return zone == Edge.BOTTOM || zone == Edge.BOTTOM_LEFT || zone == Edge.BOTTOM_RIGHT;
    }

    /**
     * Receives each resize-drag proposal: the grabbed zone and
     * the proposed window rect (parent coords) after the engine
     * min-size/view clamps. The caller applies it (setSize /
     * setPosition / layout), so adopters with pack-based sizing
     * decide how a proposed size sticks.
     */
    @FunctionalInterface
    public interface ResizeHandler {
        void resized(Edge zone, float x, float y, float width, float height);
    }

    // Resize drag (MyGUI Window-widget behavior, inferred as in
    // the class doc). Pointer down starts a resize only inside a
    // border zone (zoneAt), left button, single pointer; interior
    // presses return false so a separately attached move listener
    // or children still see them. Deltas come from the event's
    // stage coords (stable while the window itself moves under a
    // left/top drag, unlike actor-local coords) under the class
    // precondition that the window's parent sits at the stage
    // origin. Proposed rect = start rect + pointer delta on the
    // grabbed axes, clamped to the caller min sizes (queried
    // fresh per event) and to the view (right/top edges stay
    // on-stage; left/bottom drags keep the fixed edge fixed).
    // Release ends the drag; no rect is persisted here (move
    // persistence stays with dragListener; adopters with a rect
    // store persist from their handler if they want to).
    public static InputListener resizeListener(
            Actor window,
            FloatSupplier minWidth, FloatSupplier minHeight,
            FloatSupplier viewW, FloatSupplier viewH,
            ResizeHandler handler) {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(minWidth, "minWidth");
        Objects.requireNonNull(minHeight, "minHeight");
        Objects.requireNonNull(viewW, "viewW");
        Objects.requireNonNull(viewH, "viewH");
        Objects.requireNonNull(handler, "handler");
        return new InputListener() {
            private int draggingPointer = -1;
            private Edge activeZone = Edge.NONE;
            private float anchorStageX;
            private float anchorStageY;
            private float startX;
            private float startY;
            private float startW;
            private float startH;

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != 0 || draggingPointer >= 0) {
                    return false;
                }
                float stageX = event.getStageX();
                float stageY = event.getStageY();
                Edge zone = zoneAt(stageX - window.getX(), stageY - window.getY(),
                        window.getWidth(), window.getHeight());
                if (zone == Edge.NONE) {
                    return false;
                }
                draggingPointer = pointer;
                activeZone = zone;
                anchorStageX = stageX;
                anchorStageY = stageY;
                startX = window.getX();
                startY = window.getY();
                startW = window.getWidth();
                startH = window.getHeight();
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != draggingPointer) {
                    return;
                }
                float dx = event.getStageX() - anchorStageX;
                float dy = event.getStageY() - anchorStageY;
                float newX = startX;
                float newY = startY;
                float newW = startW;
                float newH = startH;
                if (movesRight(activeZone)) {
                    newW = startW + dx;
                } else if (movesLeft(activeZone)) {
                    newW = startW - dx;
                }
                if (movesTop(activeZone)) {
                    newH = startH + dy;
                } else if (movesBottom(activeZone)) {
                    newH = startH - dy;
                }
                float vw = viewW.getAsFloat();
                float vh = viewH.getAsFloat();
                float capW = movesLeft(activeZone)
                        ? startX + startW
                        : (vw > 0f ? vw - startX : Float.MAX_VALUE);
                float capH = movesBottom(activeZone)
                        ? startY + startH
                        : (vh > 0f ? vh - startY : Float.MAX_VALUE);
                newW = Math.max(Math.max(0f, minWidth.getAsFloat()), Math.min(newW, capW));
                newH = Math.max(Math.max(0f, minHeight.getAsFloat()), Math.min(newH, capH));
                if (movesLeft(activeZone)) {
                    newX = startX + startW - newW;
                }
                if (movesBottom(activeZone)) {
                    newY = startY + startH - newH;
                }
                handler.resized(activeZone, newX, newY, newW, newH);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != draggingPointer) {
                    return;
                }
                draggingPointer = -1;
                activeZone = Edge.NONE;
            }
        };
    }

    // OpenMW windowmanagerimp.cpp:1962-1986 @ f4bec41
    // (onWindowChangeCoord: clamp :1975, write regular fractions
    // :1980-1983, clear maximized :1985 via saveRegular). The
    // drag motion itself is MyGUI Window-widget behavior with no
    // handler in windowbase.cpp (inferred, see class doc).
    // The parent attaches the returned listener to the window's
    // title strip; touchDown (left button only) records the grab
    // offset, touchDragged moves + clamps live, touchUp clamps
    // once more and persists when the drag moved the window
    // (a plain click fires no coord change upstream, so it must
    // not rewrite the rect or clear maximized). store may be null
    // (defaults-only: persisting no-ops). The persist path mirrors
    // :1980-1985, which writes the regular rect and clears the
    // flag. View suppliers are queried fresh on every event (the
    // view may resize mid-drag); a non-positive view skips
    // persistence on release instead of writing garbage fractions.
    public static InputListener dragListener(
            Actor window, RectStore store, String screenName,
            FloatSupplier viewW, FloatSupplier viewH) {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(screenName, "screenName");
        Objects.requireNonNull(viewW, "viewW");
        Objects.requireNonNull(viewH, "viewH");
        return new InputListener() {
            private int draggingPointer = -1;
            private float grabOffsetX;
            private float grabOffsetY;
            private float startX;
            private float startY;

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (button != 0 || draggingPointer >= 0) {
                    return false;
                }
                // Title strip only (top border/bar): interior presses
                // belong to children (item drags, buttons, fields).
                // x/y here are window-local; the strip is at the top.
                if (y < window.getHeight() - TITLE_DRAG_STRIP) {
                    return false;
                }
                draggingPointer = pointer;
                // Stage coords: local coords shift as the window moves
                // under a still pointer, which fed back into the next
                // position and oscillated old/new positions per event.
                grabOffsetX = event.getStageX() - window.getX();
                grabOffsetY = event.getStageY() - window.getY();
                startX = window.getX();
                startY = window.getY();
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (pointer != draggingPointer) {
                    return;
                }
                float vw = viewW.getAsFloat();
                float vh = viewH.getAsFloat();
                window.setPosition(
                        clampX(event.getStageX() - grabOffsetX, window.getWidth(), vw),
                        clampY(event.getStageY() - grabOffsetY, window.getHeight(), vh));
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                if (pointer != draggingPointer) {
                    return;
                }
                draggingPointer = -1;
                float vw = viewW.getAsFloat();
                float vh = viewH.getAsFloat();
                window.setPosition(
                        clampX(window.getX(), window.getWidth(), vw),
                        clampY(window.getY(), window.getHeight(), vh));
                if (vw <= 0f || vh <= 0f
                        || (window.getX() == startX && window.getY() == startY)) {
                    return;
                }
                if (store != null) {
                    store.save(screenName, toFractions(
                            window.getX(), window.getY(),
                            window.getWidth(), window.getHeight(), vw, vh));
                }
            }
        };
    }
}

