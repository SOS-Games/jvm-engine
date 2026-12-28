package io.github.sosgames.engine.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

import org.junit.jupiter.api.Test;

/**
 * The UiWindow recipe: grow-to-min rect arithmetic (the sequence
 * the tracked windows hand-rolled), frame wiring (panel ring on
 * the window, thin ring on the body, body top-left), and
 * top-left table alignment.
 */
class UiWindowTest {

    /** Drawable with fixed insets; draws nothing. */
    private static final class StubDrawable extends BaseDrawable {
        private final float left, right, top, bottom;

        StubDrawable(float left, float right, float top, float bottom) {
            this.left = left;
            this.right = right;
            this.top = top;
            this.bottom = bottom;
        }

        @Override public void draw(Batch batch, float x, float y, float width, float height) { }
        @Override public float getLeftWidth() { return left; }
        @Override public float getRightWidth() { return right; }
        @Override public float getTopHeight() { return top; }
        @Override public float getBottomHeight() { return bottom; }
        @Override public float getMinWidth() { return 0f; }
        @Override public float getMinHeight() { return 0f; }
    }

    @Test
    void growToMinGrowsAndClampsOnStage() {
        // Fraction rect smaller than the minimum grows to it.
        float[] rect = {10f, 20f, 100f, 50f};
        UiWindow.growToMin(rect, 800f, 600f, 436f, 300f);
        assertEquals(436f, rect[2], 0.001f, "width grows to min");
        assertEquals(300f, rect[3], 0.001f, "height grows to min");
        assertEquals(10f, rect[0], 0.001f, "x untouched when it fits");
        assertEquals(20f, rect[1], 0.001f, "y untouched when it fits");

        // Position past the far edge clamps back on-stage.
        float[] edge = {700f, 550f, 436f, 300f};
        UiWindow.growToMin(edge, 800f, 600f, 436f, 300f);
        assertEquals(800f - 436f, edge[0], 0.001f, "x clamped inside stage");
        assertEquals(600f - 300f, edge[1], 0.001f, "y clamped inside stage");

        // Minimum larger than the stage caps at the stage.
        float[] tiny = {5f, 5f, 10f, 10f};
        UiWindow.growToMin(tiny, 100f, 80f, 436f, 300f);
        assertEquals(100f, tiny[2], 0.001f, "width capped by stage");
        assertEquals(80f, tiny[3], 0.001f, "height capped by stage");
        assertEquals(0f, tiny[0], 0.001f, "x pinned at 0");
        assertEquals(0f, tiny[1], 0.001f, "y pinned at 0");
    }

    @Test
    void frameWiresPanelAndThinRingsTopLeft() {
        Skin skin = UiTestSupport.testSkin();
        Drawable panel = new StubDrawable(8f, 8f, 8f, 8f);
        Drawable thin = new StubDrawable(2f, 2f, 2f, 2f);
        UiWindow.Frame frame = UiWindow.frame(skin, panel, thin);

        assertSame(panel, frame.window().getBackground(), "window carries the panel ring");
        assertSame(thin, frame.body().getBackground(), "body carries the thin ring");
        assertSame(frame.window(), frame.body().getParent(), "body sits in the window");
        assertSame(frame.body(), frame.bodyCell().getActor(), "body cell holds the body");

        frame.window().setSize(200f, 100f);
        frame.window().validate();
        // Top-left: body starts at the panel left inset and is
        // anchored to the top of the window, not centered.
        assertEquals(8f, frame.body().getX(), 0.01f, "body at panel left inset");
        assertTrue(frame.body().getY() > 50f, "body anchored at top, not centered");
    }

    @Test
    void frameToleratesNullArt() {
        Skin skin = UiTestSupport.testSkin();
        UiWindow.Frame frame = UiWindow.frame(skin, null, null);
        assertSame(null, frame.body().getBackground(), "no thin art, no body background");
        frame.window().setSize(50f, 50f);
        frame.window().validate();
        assertEquals(0f, frame.body().getX(), 0.01f, "artless body at corner");
    }

    // The frame window keeps the Table childrenOnly default; the
    // border-hit policy lives in its hit() override (FrameTable).
    // Both frame variants share it via UiWindow.windowTable.
    @Test
    void frameWindowKeepsChildrenOnlyTouchable() {
        Skin skin = UiTestSupport.testSkin();
        Drawable panel = new StubDrawable(8f, 8f, 8f, 8f);
        assertEquals(Touchable.childrenOnly, UiWindow.frame(skin, panel, null).window().getTouchable(),
            "no-caption frame window touchable");
        assertEquals(Touchable.childrenOnly,
            UiWindow.frame(skin, panel, null, null).window().getTouchable(),
            "caption frame window touchable");
        assertEquals(Touchable.childrenOnly, UiWindow.windowTable(skin).getTouchable(),
            "hand-built frame window touchable");
    }

    // Stage hits on border strips no descendant covers (left edge
    // inside the panel ring, top edge above the body) land on the
    // window itself, so window listeners (border resize/hover)
    // see them; a covered interior point still hits the child, and
    // a point outside the window hits nothing.
    @Test
    void stageHitReachesWindowOnUncoveredBorderStrips() {
        Skin skin = UiTestSupport.testSkin();
        Drawable panel = new StubDrawable(8f, 8f, 8f, 8f);
        Drawable thin = new StubDrawable(2f, 2f, 2f, 2f);
        UiWindow.Frame frame = UiWindow.frame(skin, panel, thin);
        Actor child = new Actor();
        child.setSize(40f, 40f);
        frame.body().add(child).size(40f, 40f);

        ScreenViewport viewport = new ScreenViewport();
        viewport.setWorldSize(1280f, 720f);
        Stage stage = new Stage(viewport, new UiTestSupport.NoOpBatch());
        viewport.update(1280, 720, true);
        stage.addActor(frame.window());
        frame.window().setPosition(10f, 10f);
        frame.window().setSize(200f, 100f);
        frame.window().validate();

        Vector2 left = frame.window().localToStageCoordinates(new Vector2(2f, 50f));
        assertSame(frame.window(), stage.hit(left.x, left.y, true), "left border strip hits window");
        Vector2 top = frame.window().localToStageCoordinates(new Vector2(100f, 99f));
        assertSame(frame.window(), stage.hit(top.x, top.y, true), "top border strip hits window");
        Vector2 centre = child.localToStageCoordinates(new Vector2(20f, 20f));
        assertSame(child, stage.hit(centre.x, centre.y, true), "covered interior still hits child");
        Vector2 interior = frame.window().localToStageCoordinates(new Vector2(100f, 20f));
        assertNull(stage.hit(interior.x, interior.y, true),
            "uncovered interior still misses (pass-through unchanged)");
        assertNull(stage.hit(5f, 5f, true), "outside the window hits nothing");
    }

    @Test
    void tlTablesAreTopLeftAligned() {
        Skin skin = UiTestSupport.testSkin();
        Table table = UiWindow.tl(skin);
        table.add(new Actor()).size(20f, 10f);
        table.setSize(100f, 50f);
        table.validate();
        Actor child = table.getChildren().get(0);
        assertEquals(0f, child.getX(), 0.01f, "child at left edge, not centered");
        assertTrue(child.getY() + child.getHeight() <= 50.01f, "child inside table height");
    }

    @Test
    void clampPositionKeepsActorOnStage() {
        Actor actor = new Actor();
        actor.setSize(100f, 50f);
        actor.setPosition(-20f, 590f);
        UiWindow.clampPosition(actor, 800f, 600f);
        assertEquals(0f, actor.getX(), 0.001f, "negative x pinned");
        assertEquals(550f, actor.getY(), 0.001f, "y clamped so bottom edge fits");
    }
}
