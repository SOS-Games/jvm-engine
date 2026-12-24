package io.github.sosgames.engine.ui;

/**
 * Letterbox fitting for fullscreen images (backgrounds, video).
 * Pure padding math; drawing the fitted rectangle is the
 * caller's job. The same integer-padding computation appears in
 * BackgroundImage::adjustSize and VideoWidget::autoResize.
 */
public final class AspectFit {

    private AspectFit() {
    }

    // OpenMW mwgui/backgroundimage.cpp:37-49 @ f4bec41
    // OpenMW mwgui/videowidget.cpp:100-117 @ f4bec41 (same padding math; stretch passes aspect 0)
    /**
     * Fits aspect (width/height) inside the area, returning
     * {x, y, width, height}. Aspect 0 means stretch: the full
     * area is returned, matching BackgroundImage mAspect 0 and
     * VideoWidget stretch. OpenMW sizes are ints, so fractional
     * areas truncate toward zero first, then paddings follow the
     * C++ int casts and integer halving exactly: left padding is
     * max(0, (areaW - areaH*aspect) / 2) with truncating casts,
     * and likewise for top. Negative aspects are not clamped in
     * OpenMW and are not clamped here.
     */
    public static float[] fit(float areaW, float areaH, double aspect) {
        if (aspect == 0) {
            return new float[] {0f, 0f, areaW, areaH};
        }
        int screenW = (int) areaW;
        int screenH = (int) areaH;
        int leftPadding = Math.max(0, (int) (screenW - screenH * aspect) / 2);
        int topPadding = Math.max(0, (int) (screenH - screenW / aspect) / 2);
        return new float[] {
            leftPadding,
            topPadding,
            screenW - leftPadding * 2,
            screenH - topPadding * 2
        };
    }
}
