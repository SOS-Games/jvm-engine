package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Window fitting, gui scale, and tracked-fraction placement math. */
class UiScaleTest {
    @Test
    void windowFitsStage() {
        // Regression: the debug window at its real preferred size.
        float[] fit = UiScale.fitWindow(468, 442, 800, 600);
        assertInside(fit, 800, 600);
        assertEquals(468f, fit[0], 0.001f);
        assertEquals(442f, fit[1], 0.001f);
    }

    @Test
    void oversizedPreferencesClampInside() {
        float[] fit = UiScale.fitWindow(2000, 2000, 800, 600);
        assertInside(fit, 800, 600);
        assertEquals(UiScale.MAX_WINDOW_W, fit[0], 0.001f);
        assertEquals(576f, fit[1], 0.001f);
    }

    @Test
    void tinyStageStillFits() {
        float[] fit = UiScale.fitWindow(468, 442, 320, 240);
        assertInside(fit, 320, 240);
        assertEquals(296f, fit[0], 0.001f);
        assertEquals(216f, fit[1], 0.001f);
    }

    // Hand values from the OpenMW formulae (windowmanagerimp.cpp:207-212,
    // 1931-1934; myguirendermanager.cpp:497; settings-default.cfg:694-878).
    @Test
    void guiScaleDefaultsAndClamps() {
        assertEquals(1f, UiScale.guiScale(1f, 800, 800), 0.001f);
        assertEquals(1f, UiScale.guiScale(1f, 1920, 1920), 0.001f);
        assertEquals(2f, UiScale.guiScale(2f, 800, 800), 0.001f);
        assertEquals(0.5f, UiScale.guiScale(0.4f, 800, 800), 0.001f);
        assertEquals(8f, UiScale.guiScale(9f, 800, 800), 0.001f);
        // HiDPI: int(drawableW/windowW) multiplies (1600/800 = 2).
        assertEquals(2f, UiScale.guiScale(1f, 1600, 800), 0.001f);
        // Truncation: 1500/800 = 1 in C++ int division.
        assertEquals(1f, UiScale.guiScale(1f, 1500, 800), 0.001f);
        // Zero product keeps factor 1 (RenderManager guard).
        assertEquals(1f, UiScale.guiScale(1f, 400, 800), 0.001f);
    }

    @Test
    void fractionalScalesSnapToIntegers() {
        // Shrink preferred while the change stays within 25%.
        assertEquals(1f, UiScale.guiScale(1.25f, 800, 800), 0.001f);
        assertEquals(2f, UiScale.guiScale(2.5f, 800, 800), 0.001f);
        assertEquals(2f, UiScale.guiScale(1.25f, 1600, 800), 0.001f);
        // Too far down: grow to the next integer instead.
        assertEquals(2f, UiScale.guiScale(1.9f, 800, 800), 0.001f);
        assertEquals(3f, UiScale.guiScale(2.9f, 800, 800), 0.001f);
        // Near-integer fractions pass through for supersampling.
        assertEquals(1.1f, UiScale.guiScale(1.1f, 800, 800), 0.001f);
        assertEquals(2.1f, UiScale.guiScale(2.1f, 800, 800), 0.001f);
        // Sub-1.05 factors are untouched.
        assertEquals(1.04f, UiScale.guiScale(1.04f, 800, 800), 0.001f);
        assertEquals(0.75f, UiScale.guiScale(0.75f, 800, 800), 0.001f);
    }

    @Test
    void viewSizeTruncatesPerAxis() {
        assertEquals(800, UiScale.viewSize(800, 600, 1f)[0]);
        assertEquals(600, UiScale.viewSize(800, 600, 1f)[1]);
        assertEquals(400, UiScale.viewSize(800, 600, 2f)[0]);
        assertEquals(300, UiScale.viewSize(800, 600, 2f)[1]);
        assertEquals(640, UiScale.viewSize(1280, 720, 2f)[0]);
        assertEquals(360, UiScale.viewSize(1280, 720, 2f)[1]);
        assertEquals(3840, UiScale.viewSize(1920, 1080, 0.5f)[0]);
        assertEquals(2160, UiScale.viewSize(1920, 1080, 0.5f)[1]);
    }

    @Test
    void fractionRectsMatchTrackedDefaults() {
        // stats .015,.015,.4275,.45 at 800x600: x12 top9 w342 h270.
        float[] r = UiScale.fractionRect(0.015f, 0.015f, 0.4275f, 0.45f, 800, 600);
        assertRect(r, 12, 321, 342, 270);
        // spells .63,.39,.36,.51 at 1280x720: x806 top280 w460 h367.
        r = UiScale.fractionRect(0.63f, 0.39f, 0.36f, 0.51f, 1280, 720);
        assertRect(r, 806, 73, 460, 367);
        // map .63,.015,.36,.37 at 1920x1080: x1209 top16 w691 h399.
        r = UiScale.fractionRect(0.63f, 0.015f, 0.36f, 0.37f, 1920, 1080);
        assertRect(r, 1209, 665, 691, 399);
        // inventory .015,.54,.45,.38 at 1280x720: x19 top388 w576 h273.
        r = UiScale.fractionRect(0.015f, 0.54f, 0.45f, 0.38f, 1280, 720);
        assertRect(r, 19, 59, 576, 273);
        // maximized map .015,.02,.97,.875 at 800x600: x12 top12 w776 h525.
        r = UiScale.fractionRect(0.015f, 0.02f, 0.97f, 0.875f, 800, 600);
        assertRect(r, 12, 63, 776, 525);
    }

    @Test
    void fractionRectClampsOnScreen() {
        float[] r = UiScale.fractionRect(0.9f, 0.9f, 0.5f, 0.5f, 800, 600);
        assertRect(r, 400, 0, 400, 300);
    }

    @Test
    void statsPanesFollowRatioAndMinimums() {
        // statswindow.cpp:104-139: ratio .44, min full 500, offset 24.
        assertEquals(352f, UiScale.statsPanes(800)[0], 0.001f);
        assertEquals(1f, UiScale.statsPanes(800)[1], 0.001f);
        assertEquals(220f, UiScale.statsPanes(342)[0], 0.001f);
        assertEquals(1f, UiScale.statsPanes(342)[1], 0.001f);
        assertEquals(176f, UiScale.statsPanes(200)[0], 0.001f);
        assertEquals(0f, UiScale.statsPanes(200)[1], 0.001f);
    }

    private static void assertRect(float[] r, float x, float yBottom, float w, float h) {
        assertEquals(x, r[0], 0.001f, "x");
        assertEquals(yBottom, r[1], 0.001f, "yBottom");
        assertEquals(w, r[2], 0.001f, "w");
        assertEquals(h, r[3], 0.001f, "h");
    }

    private static void assertInside(float[] fit, float stageW, float stageH) {
        float w = fit[0], h = fit[1], x = fit[2], y = fit[3];
        assertTrue(w >= 0 && h >= 0, "negative size");
        assertTrue(x >= 0 && y >= 0, "negative position x=" + x + " y=" + y);
        assertTrue(x + w <= stageW + 0.001f, "right edge " + (x + w) + " > " + stageW);
        assertTrue(y + h <= stageH + 0.001f, "top edge " + (y + h) + " > " + stageH);
    }
}
