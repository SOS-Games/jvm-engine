package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.core.WindowRect;

/**
 * GUI scale and tracked-window placement math, ported from OpenMW.
 * Pure math so layout bounds can be unit-tested without a window.
 *
 * OpenMW gui scale (windowmanagerimp.cpp:207-212 @ f4bec41): the user
 * factor ([GUI] scaling factor, clamped [0.5,8]) times the integer
 * drawable/window width ratio (HiDPI), applied by shrinking the
 * virtual view (myguirendermanager.cpp:488-507). At the default 1.0
 * on a 1x display the factor is 1 and the view equals the physical
 * size; layout units only diverge from pixels when the user factor
 * or the display ratio differs.
 */
public final class UiScale {
    public static final float MARGIN = 12f;
    public static final float MAX_WINDOW_W = 480f;

    private UiScale() {
    }

    /**
     * Fit a window of preferred size inside the stage with margins.
     * Returns {width, height, x, y} guaranteed inside the stage whenever
     * the stage is at least margin-sized; the window hugs the top-left.
     */
    /**
     * Combined gui scale factor: clamp(user, 0.5, 8) * (drawableW /
     * windowW) with C++ int/int truncation (windowmanagerimp.cpp:
     * 207-212 @ f4bec41). A zero product (drawable narrower than the
     * window) keeps factor 1, mirroring the RenderManager guard
     * (myguirendermanager.cpp:358-359 @ f4bec41).
     */
    public static float guiScale(float userFactor, int drawableW, int windowW) {
        float user = Float.isFinite(userFactor) ? Math.max(0.5f, Math.min(8f, userFactor)) : 1f;
        int ratio = windowW > 0 ? drawableW / windowW : 1;
        float combined = user * ratio;
        return combined == 0f ? 1f : snapToInteger(combined);
    }

    /**
     * Snap a fractional combined scale to an integer when the size
     * change stays modest (shrink preferred, at most 25%). Bitmap
     * font atlases and icons are authored at 1x texels; at an integer
     * scale every texel lands on whole pixels (see the supersampled
     * stage draw in the game), while fractional scales magnify them
     * unevenly (nearest shimmer) or softly (linear). Near-integer
     * factors (fraction under 0.2) pass through for supersampling.
     */
    public static float snapToInteger(float combined) {
        if (combined < 1.05f) {
            return combined;
        }
        float fl = (float) Math.floor(combined);
        float frac = combined - fl;
        if (frac < 0.2f) {
            return combined;
        }
        float down = Math.max(1f, fl);
        if (down / combined >= 0.75f) {
            return down;
        }
        return fl + 1f;
    }

    /**
     * Virtual view size in layout units: int(phys / scale) per axis,
     * floored at 1 (myguirendermanager.cpp:490-497 @ f4bec41).
     */
    public static int[] viewSize(int physW, int physH, float scale) {
        float inv = scale == 0f ? 1f : 1f / scale;
        return new int[] {Math.max(1, (int) (physW * inv)), Math.max(1, (int) (physH * inv))};
    }

    /** Stage units per physical pixel so stage width equals the virtual view width. */
    public static float unitsPerPixel(int physW, int physH, float scale) {
        if (physW <= 0) {
            return scale == 0f ? 1f : 1f / scale;
        }
        return viewSize(physW, physH, scale)[0] / (float) physW;
    }

    /**
     * Tracked-window rect from fractions of the virtual view, clamped
     * on-screen (trackWindow windowmanagerimp.cpp:1931-1937 and
     * clampWindowCoordinates windowbase.cpp:107-133 @ f4bec41).
     * Fractions are x/y/w/h with y measured from the top (MyGUI
     * y-down); returns {x, yBottom, w, h} in scene2d y-up units.
     * Component truncation mirrors the C++ static_cast&lt;int&gt; casts.
     */
    public static float[] fractionRect(float fx, float fy, float fw, float fh,
                                       float viewW, float viewH) {
        int vw = Math.max(0, (int) viewW);
        int vh = Math.max(0, (int) viewH);
        int w = Math.max(0, Math.min(vw, (int) (fw * vw)));
        int h = Math.max(0, Math.min(vh, (int) (fh * vh)));
        int left = Math.max(0, (int) (fx * vw));
        int top = Math.max(0, (int) (fy * vh));
        if (left + w > vw) {
            left = vw - w;
        }
        if (top + h > vh) {
            top = vh - h;
        }
        return new float[] {left, vh - top - h, w, h};
    }


    /**
     * Stats pane split (statswindow.cpp:104-139 @ f4bec41): left pane
     * ratio 0.44 of the window width, minimum full width 500 (the
     * layout size, mMinFullWidth), 24px left offset. Returns
     * {leftWidth, rightVisible(0/1)}; below the minimum offset width
     * the right pane hides and the left pane takes width - 24.
     */
    public static float[] statsPanes(float windowW) {
        float leftRatio = 0.44f;
        int leftOffset = 24;
        int minFull = 500;
        int minLeft = (int) (minFull * leftRatio);
        if (windowW < minLeft + leftOffset) {
            return new float[] {Math.max(0f, windowW - leftOffset), 0f};
        }
        if (windowW < minFull) {
            return new float[] {minLeft, 1f};
        }
        return new float[] {(int) (leftRatio * windowW), 1f};
    }

    /**
     * Inventory left-pane width (inventorywindow.cpp adjustPanes
     * @ f4bec41): (mainHeight - 44 - armorHeight) * 0.5, the fixed
     * 0.5 avatar aspect. mainHeight is the client height.
     */
    public static float inventoryLeftWidth(float clientH, float armorH) {
        return (int) ((clientH - 44f - armorH) * 0.5f);
    }

    /** Tracked-window variant: fractions come from a {@code WindowRect} DTO. */
    public static float[] fractionRect(WindowRect r, float viewW, float viewH) {
        return fractionRect(r.x(), r.y(), r.w(), r.h(), viewW, viewH);
    }

    public static float[] fitWindow(float prefW, float prefH, float stageW, float stageH) {
        float maxW = Math.max(0f, Math.min(MAX_WINDOW_W, stageW - 2f * MARGIN));
        float maxH = Math.max(0f, stageH - 2f * MARGIN);
        float w = Math.min(prefW, maxW);
        float h = Math.min(prefH, maxH);
        float x = Math.min(MARGIN, Math.max(0f, stageW - w));
        float y = Math.min(stageH - h - MARGIN, Math.max(0f, stageH - h));
        return new float[] {w, h, x, y};
    }
}
