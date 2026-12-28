package io.github.sosgames.engine.ui;

import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WindowChrome border zones and resize drag. Zone hit map mirrors
 * the MW_Window skin (openmw_windows.skin.xml @ f4bec41): outer
 * 4px border (:466-477) plus inner ring at inset 4 (:524-535)
 * spans the outer 8px; 4x4 corners with 10px expanded strips
 * (:480-521) reach 14px along an edge. Window 200x150, scene2d
 * coords (y up). Drag proposals are start rect + pointer delta
 * (stage coords), min-size and view clamped; expectations are
 * arithmetic shown per case.
 */
class WindowResizeTest {

    @BeforeAll
    static void initGdx() {
        UiTestSupport.initGdx();
    }

    private static WindowChrome.Edge at(float x, float y) {
        return WindowChrome.zoneAt(x, y, 200f, 150f);
    }

    // Zone constants: outer ring 4px + inner ring at inset 4;
    // corner 4px + expanded strip 10px (skin offsets above).
    @Test
    void zoneConstantsMatchSkinGeometry() {
        assertEquals(8f, WindowChrome.EDGE_ZONE, 0f);
        assertEquals(14f, WindowChrome.CORNER_ZONE, 0f);
    }

    // Straight edges both rings: (4,75)/(6,75) LEFT, (196,75)
    // RIGHT, (100,4) BOTTOM, (100,146) TOP.
    @Test
    void straightEdgeZones() {
        assertEquals(WindowChrome.Edge.LEFT, at(4f, 75f));
        assertEquals(WindowChrome.Edge.LEFT, at(6f, 75f));
        assertEquals(WindowChrome.Edge.RIGHT, at(196f, 75f));
        assertEquals(WindowChrome.Edge.BOTTOM, at(100f, 4f));
        assertEquals(WindowChrome.Edge.TOP, at(100f, 146f));
    }

    // Corners: TL (4,146) and BR (196,4); TR (196,146) and BL (4,4).
    @Test
    void cornerZones() {
        assertEquals(WindowChrome.Edge.TOP_LEFT, at(4f, 146f));
        assertEquals(WindowChrome.Edge.BOTTOM_RIGHT, at(196f, 4f));
        assertEquals(WindowChrome.Edge.TOP_RIGHT, at(196f, 146f));
        assertEquals(WindowChrome.Edge.BOTTOM_LEFT, at(4f, 4f));
    }

    // Expanded strips reach 14px along an edge at edge depth:
    // (12,146)/(4,140) TOP_LEFT, (12,4)/(4,12) BOTTOM_LEFT,
    // (188,146) TOP_RIGHT. Past the strip: (20,4) BOTTOM,
    // (4,20) LEFT.
    @Test
    void expandedCornerStripZones() {
        assertEquals(WindowChrome.Edge.TOP_LEFT, at(12f, 146f));
        assertEquals(WindowChrome.Edge.TOP_LEFT, at(4f, 140f));
        assertEquals(WindowChrome.Edge.BOTTOM_LEFT, at(12f, 4f));
        assertEquals(WindowChrome.Edge.BOTTOM_LEFT, at(4f, 12f));
        assertEquals(WindowChrome.Edge.TOP_RIGHT, at(188f, 146f));
        assertEquals(WindowChrome.Edge.BOTTOM, at(20f, 4f));
        assertEquals(WindowChrome.Edge.LEFT, at(4f, 20f));
    }

    // Interior/centre, exactly 8px in, and the diagonal notch
    // (12,140) inside both 14px reaches but neither edge strip.
    @Test
    void interiorBoundariesAndNotchAreNone() {
        assertEquals(WindowChrome.Edge.NONE, at(100f, 75f));
        assertEquals(WindowChrome.Edge.NONE, at(8f, 75f));
        assertEquals(WindowChrome.Edge.NONE, at(192f, 75f));
        assertEquals(WindowChrome.Edge.NONE, at(12f, 140f));
    }

    @Test
    void outsideAndDegenerateAreNone() {
        assertEquals(WindowChrome.Edge.NONE, at(-1f, 75f));
        assertEquals(WindowChrome.Edge.NONE, at(201f, 75f));
        assertEquals(WindowChrome.Edge.NONE, at(100f, -1f));
        assertEquals(WindowChrome.Edge.NONE, at(100f, 151f));
        assertEquals(WindowChrome.Edge.NONE,
                WindowChrome.zoneAt(4f, 4f, 0f, 150f));
        assertEquals(WindowChrome.Edge.NONE,
                WindowChrome.zoneAt(4f, 4f, 200f, 0f));
    }

    /** Records the latest proposal and the call count. */
    private static final class Recorder implements WindowChrome.ResizeHandler {
        WindowChrome.Edge zone;
        float x, y, w, h;
        int calls;

        @Override
        public void resized(WindowChrome.Edge zone, float x, float y, float w, float h) {
            this.zone = zone;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            calls++;
        }
    }

    private static InputEvent event(float stageX, float stageY) {
        InputEvent event = new InputEvent();
        event.setStageX(stageX);
        event.setStageY(stageY);
        return event;
    }

    private static Group windowAt(float x, float y) {
        Group window = new Group();
        window.setSize(200f, 150f);
        window.setPosition(x, y);
        return window;
    }

    private static InputListener resizeListener(Group window, Recorder recorder) {
        return WindowChrome.resizeListener(window,
                () -> 120f, () -> 90f, () -> 800f, () -> 600f, recorder);
    }

    // Right edge: window 200x150 at (100,100); press stage
    // (296,175) = local (196,75) RIGHT; drag to (346,175):
    // dx = 50 -> w = 200+50 = 250, x/y unchanged.
    @Test
    void rightEdgeDragReportsGrownWidth() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertTrue(listener.touchDown(event(296f, 175f), 296f, 175f, 0, 0));
        listener.touchDragged(event(346f, 175f), 346f, 175f, 0);
        assertEquals(1, rec.calls);
        assertEquals(WindowChrome.Edge.RIGHT, rec.zone);
        assertEquals(100f, rec.x, 0f);
        assertEquals(100f, rec.y, 0f);
        assertEquals(250f, rec.w, 0f);
        assertEquals(150f, rec.h, 0f);
        listener.touchUp(event(346f, 175f), 346f, 175f, 0, 0);
    }

    // Left edge: press stage (104,175) = local (4,75) LEFT; drag
    // to (54,175): dx = -50 -> w = 200+50 = 250, right edge fixed
    // at 100+200 = 300, so x = 300-250 = 50.
    @Test
    void leftEdgeDragMovesXAndKeepsRightEdgeFixed() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertTrue(listener.touchDown(event(104f, 175f), 104f, 175f, 0, 0));
        listener.touchDragged(event(54f, 175f), 54f, 175f, 0);
        assertEquals(WindowChrome.Edge.LEFT, rec.zone);
        assertEquals(50f, rec.x, 0f);
        assertEquals(250f, rec.w, 0f);
        listener.touchUp(event(54f, 175f), 54f, 175f, 0, 0);
    }

    // Top edge: press stage (200,246) = local (100,146) TOP; drag
    // to (200,276): dy = 30 -> h = 150+30 = 180, y unchanged.
    // Bottom-left corner: press stage (104,104) = local (4,4);
    // drag to (74,74): dx = dy = -30 -> w = 230, h = 180,
    // x = 300-230 = 70, y = 250-180 = 70.
    @Test
    void topEdgeAndCornerDragsReportBothAxes() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertTrue(listener.touchDown(event(200f, 246f), 200f, 246f, 0, 0));
        listener.touchDragged(event(200f, 276f), 200f, 276f, 0);
        assertEquals(WindowChrome.Edge.TOP, rec.zone);
        assertEquals(180f, rec.h, 0f);
        assertEquals(100f, rec.y, 0f);
        listener.touchUp(event(200f, 276f), 200f, 276f, 0, 0);

        assertTrue(listener.touchDown(event(104f, 104f), 104f, 104f, 0, 0));
        listener.touchDragged(event(74f, 74f), 74f, 74f, 0);
        assertEquals(WindowChrome.Edge.BOTTOM_LEFT, rec.zone);
        assertEquals(70f, rec.x, 0f);
        assertEquals(70f, rec.y, 0f);
        assertEquals(230f, rec.w, 0f);
        assertEquals(180f, rec.h, 0f);
        listener.touchUp(event(74f, 74f), 74f, 74f, 0, 0);
    }

    // Min clamp (120x90): right drag from stage x 296 to 50
    // (dx = -246) proposes w = 200-246 = -46 -> clamped to 120.
    // Left drag from 104 to 500 (dx = 396) proposes w = -196 ->
    // 120 with the right edge fixed: x = 300-120 = 180.
    @Test
    void proposalsClampToMinSize() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertTrue(listener.touchDown(event(296f, 175f), 296f, 175f, 0, 0));
        listener.touchDragged(event(50f, 175f), 50f, 175f, 0);
        assertEquals(120f, rec.w, 0f);
        listener.touchUp(event(50f, 175f), 50f, 175f, 0, 0);

        assertTrue(listener.touchDown(event(104f, 175f), 104f, 175f, 0, 0));
        listener.touchDragged(event(500f, 175f), 500f, 175f, 0);
        assertEquals(120f, rec.w, 0f);
        assertEquals(180f, rec.x, 0f);
        listener.touchUp(event(500f, 175f), 500f, 175f, 0, 0);
    }

    // View clamp (800x600): right drag to stage x 2000 proposes
    // w = 200 + (2000-296) = 1904 -> capped at 800-100 = 700 so
    // the right edge stays on-stage (100+700 = 800).
    @Test
    void proposalsClampToView() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertTrue(listener.touchDown(event(296f, 175f), 296f, 175f, 0, 0));
        listener.touchDragged(event(2000f, 175f), 2000f, 175f, 0);
        assertEquals(700f, rec.w, 0f);
        listener.touchUp(event(2000f, 175f), 2000f, 175f, 0, 0);
    }

    // Interior press (stage 200,175 = local 100,75) starts no
    // resize and later moves report nothing; a right-button
    // press on the edge likewise (left button only, as in
    // dragListener).
    @Test
    void interiorAndNonPrimaryPressesStartNoResize() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertFalse(listener.touchDown(event(200f, 175f), 200f, 175f, 0, 0));
        listener.touchDragged(event(300f, 175f), 300f, 175f, 0);
        assertEquals(0, rec.calls);

        assertFalse(listener.touchDown(event(296f, 175f), 296f, 175f, 0, 1));
        listener.touchDragged(event(346f, 175f), 346f, 175f, 0);
        assertEquals(0, rec.calls);
    }

    // Pointer discipline + release: during pointer-0 drag,
    // pointer-1 moves/releases are ignored and the drag survives
    // them; after pointer-0 release, moves report nothing and a
    // fresh press starts a new drag.
    @Test
    void releaseEndsDragAndOtherPointerIsIgnored() {
        Group window = windowAt(100f, 100f);
        Recorder rec = new Recorder();
        InputListener listener = resizeListener(window, rec);

        assertTrue(listener.touchDown(event(296f, 175f), 296f, 175f, 0, 0));
        listener.touchDragged(event(346f, 175f), 346f, 175f, 1);
        assertEquals(0, rec.calls);
        listener.touchDragged(event(346f, 175f), 346f, 175f, 0);
        assertEquals(1, rec.calls);
        listener.touchUp(event(346f, 175f), 346f, 175f, 1, 0);
        listener.touchDragged(event(396f, 175f), 396f, 175f, 0);
        assertEquals(2, rec.calls);
        assertEquals(300f, rec.w, 0f);

        listener.touchUp(event(396f, 175f), 396f, 175f, 0, 0);
        listener.touchDragged(event(446f, 175f), 446f, 175f, 0);
        assertEquals(2, rec.calls);

        assertTrue(listener.touchDown(event(296f, 175f), 296f, 175f, 0, 0));
        listener.touchDragged(event(346f, 175f), 346f, 175f, 0);
        assertEquals(3, rec.calls);
        listener.touchUp(event(346f, 175f), 346f, 175f, 0, 0);
    }

    @Test
    void nullArgumentsRejected() {
        Group window = windowAt(0f, 0f);
        Recorder rec = new Recorder();
        assertThrows(NullPointerException.class,
                () -> WindowChrome.resizeListener(null, () -> 1f, () -> 1f, () -> 1f, () -> 1f, rec));
        assertThrows(NullPointerException.class,
                () -> WindowChrome.resizeListener(window, null, () -> 1f, () -> 1f, () -> 1f, rec));
        assertThrows(NullPointerException.class,
                () -> WindowChrome.resizeListener(window, () -> 1f, null, () -> 1f, () -> 1f, rec));
        assertThrows(NullPointerException.class,
                () -> WindowChrome.resizeListener(window, () -> 1f, () -> 1f, null, () -> 1f, rec));
        assertThrows(NullPointerException.class,
                () -> WindowChrome.resizeListener(window, () -> 1f, () -> 1f, () -> 1f, null, rec));
        assertThrows(NullPointerException.class,
                () -> WindowChrome.resizeListener(window, () -> 1f, () -> 1f, () -> 1f, () -> 1f, null));
    }
}
