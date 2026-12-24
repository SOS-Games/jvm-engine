package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Letterbox cases hand-computed from backgroundimage.cpp:44-48 integer padding. */
class AspectFitTest {
    private static final float EPS = 0.001f;

    @Test
    void aspectZeroStretchesToFullArea() {
        float[] fit = AspectFit.fit(800, 600, 0);
        assertFit(fit, 0, 0, 800, 600);
    }

    @Test
    void wideContentPadsTopAndBottom() {
        // aspect 2 in 800x600: left=(int)(800-600*2)/2=-400/2 -> max(0)=0;
        // top=(int)(600-800/2)/2=(int)200/2=100; size 800 x (600-200)=400.
        assertFit(AspectFit.fit(800, 600, 2.0), 0, 100, 800, 400);
    }

    @Test
    void wideContentInTallArea() {
        // aspect 2 in 600x800: left=(int)(600-1600)/2 -> 0;
        // top=(int)(800-300)/2=250; size 600 x (800-500)=300.
        assertFit(AspectFit.fit(600, 800, 2.0), 0, 250, 600, 300);
    }

    @Test
    void squareAreaWithWideAspect() {
        // aspect 2 in 1000x1000: left -> 0; top=(int)(1000-500)/2=250; height 1000-500=500.
        assertFit(AspectFit.fit(1000, 1000, 2.0), 0, 250, 1000, 500);
    }

    @Test
    void tallContentPadsSides() {
        // aspect 0.5 in 800x600: left=(int)(800-300)/2=250;
        // top=(int)(600-1600)/2 -> 0; width 800-500=300.
        assertFit(AspectFit.fit(800, 600, 0.5), 250, 0, 300, 600);
    }

    @Test
    void fourThreePillarboxesWideStage() {
        // 4/3 in 1600x900: left=(int)(1600-900*4/3)/2=(int)400/2=200;
        // top=(int)(900-1600/(4/3))/2=(int)(-300)/2 -> 0; width 1600-400=1200.
        assertFit(AspectFit.fit(1600, 900, 4.0 / 3.0), 200, 0, 1200, 900);
    }

    @Test
    void oddDifferencesTruncateTowardZero() {
        // 801x601 aspect 2: left=(int)(801-1202)/2=-401/2=-200 (trunc toward zero) -> max(0)=0;
        // top=(int)(601-400.5)/2=(int)200.5/2=200/2=100; height 601-200=401.
        assertFit(AspectFit.fit(801, 601, 2.0), 0, 100, 801, 401);
    }

    @Test
    void fractionalAreaTruncatesToIntFirst() {
        // OpenMW sizes are ints: (int)800.9=800, (int)600.9=600, so same as 800x600 aspect 2.
        assertFit(AspectFit.fit(800.9f, 600.9f, 2.0), 0, 100, 800, 400);
    }

    private static void assertFit(float[] fit, float x, float y, float w, float h) {
        assertEquals(x, fit[0], EPS, "x");
        assertEquals(y, fit[1], EPS, "y");
        assertEquals(w, fit[2], EPS, "width");
        assertEquals(h, fit[3], EPS, "height");
    }
}
