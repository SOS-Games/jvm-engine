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
                draggingPointer = pointer;
                grabOffsetX = x - window.getX();
                grabOffsetY = y - window.getY();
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
                        clampX(x - grabOffsetX, window.getWidth(), vw),
                        clampY(y - grabOffsetY, window.getHeight(), vh));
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

