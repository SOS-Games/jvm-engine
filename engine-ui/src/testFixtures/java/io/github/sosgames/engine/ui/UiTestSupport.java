package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.TitlePlate;

import io.github.sosgames.engine.ui.ClippedGroup;

import io.github.sosgames.engine.ui.FrameDrawable;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;

import java.lang.reflect.Proxy;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless scene2d harness for window layout/interaction tests.
 * One mock-GL application per test JVM; screens are laid out at a
 * fixed 1280x720 stage size, mirroring the in-game onResize path.
 */
public final class UiTestSupport {
    public static final float STAGE_W = 1280f;
    public static final float STAGE_H = 720f;

    private static boolean started;

    private UiTestSupport() {
    }

    public static synchronized void initGdx() {
        if (started) {
            return;
        }
        started = true;
        HeadlessApplicationConfiguration config = new HeadlessApplicationConfiguration();
        config.updatesPerSecond = 0;
        new HeadlessApplication(new ApplicationAdapter() {
        }, config);
        // Stage only fires mouse enter/exit for Desktop-like app types;
        // the headless type suppresses it. Report Desktop so synthetic
        // mouse moves drive hover exactly as in game.
        if (Gdx.app != null) {
            com.badlogic.gdx.Application realApp = Gdx.app;
            Gdx.app = (com.badlogic.gdx.Application) java.lang.reflect.Proxy.newProxyInstance(
                UiTestSupport.class.getClassLoader(),
                new Class<?>[] {com.badlogic.gdx.Application.class},
                (proxy, method, args) -> {
                    if ("getType".equals(method.getName())) {
                        return com.badlogic.gdx.Application.ApplicationType.Desktop;
                    }
                    try {
                        return method.invoke(realApp, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        }
        // Camera.unproject reads Gdx.graphics height; the mock reports 0,
        // which mirrors every input Y. Report the harness stage size.
        if (Gdx.graphics instanceof com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics) {
            Gdx.graphics = new com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics() {
                @Override public int getWidth() {
                    return (int) STAGE_W;
                }

                @Override public int getHeight() {
                    return (int) STAGE_H;
                }

                @Override public int getBackBufferWidth() {
                    return (int) STAGE_W;
                }

                @Override public int getBackBufferHeight() {
                    return (int) STAGE_H;
                }
            };
        }
        ensureGl();
    }

    private static GL20 glStub;

    /**
     * The headless backend leaves Gdx.gl unset (and its loop thread
     * may clear it after startup); seat an inert GL stub whenever
     * it is missing. Texture and font construction only needs
     * inert replies, and shader status reads report success.
     */
    public static void ensureGl() {
        if (Gdx.gl != null) {
            return;
        }
        if (glStub == null) {
            glStub = (GL20) Proxy.newProxyInstance(UiTestSupport.class.getClassLoader(),
                new Class<?>[] {GL20.class}, (proxy, method, args) -> {
                    if (method.getName().startsWith("glGet")
                        && args != null && args.length > 0
                        && args[args.length - 1] instanceof java.nio.IntBuffer buffer) {
                        buffer.rewind();
                        if (buffer.remaining() > 0) {
                            buffer.put(0, 1);
                        }
                        return null;
                    }
                    Class<?> result = method.getReturnType();
                    if (result == boolean.class) {
                        return false;
                    }
                    if (result == int.class) {
                        return method.getName().startsWith("glGen") ? 1 : 0;
                    }
                    if (result == long.class) {
                        return 0L;
                    }
                    if (result == float.class) {
                        return 0f;
                    }
                    if (result == double.class) {
                        return 0d;
                    }
                    if (result == String.class) {
                        return "";
                    }
                    return null;
                });
        }
        Gdx.gl = glStub;
        Gdx.gl20 = glStub;
    }

    /** Skin with every default style the wired screens look up. */
    public static Skin testSkin() {
        initGdx();
        ensureGl();
        BitmapFont font = new BitmapFont();
        Skin skin = new Skin();
        skin.add("default", font);
        skin.add("default", new Label.LabelStyle(font, Color.WHITE));
        Label.LabelStyle title = new Label.LabelStyle(font, Color.WHITE);
        skin.add("title", title);
        TextButton.TextButtonStyle buttons = new TextButton.TextButtonStyle();
        buttons.font = font;
        buttons.fontColor = Color.WHITE;
        skin.add("default", buttons);
        skin.add("default", new com.badlogic.gdx.scenes.scene2d.ui.Window.WindowStyle(
            font, Color.WHITE, null));
        TextField.TextFieldStyle fields = new TextField.TextFieldStyle();
        fields.font = font;
        fields.fontColor = Color.WHITE;
        skin.add("default", fields);
        com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable patch =
            new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
                new com.badlogic.gdx.graphics.g2d.TextureRegion(
                    new com.badlogic.gdx.graphics.Texture(
                        new com.badlogic.gdx.graphics.Pixmap(8, 8, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888))));
        Slider.SliderStyle sliders = new Slider.SliderStyle(patch, patch);
        skin.add("default-horizontal", sliders);
        skin.add("default", new ScrollPane.ScrollPaneStyle());
        ProgressBar.ProgressBarStyle bars = new ProgressBar.ProgressBarStyle(patch, patch);
        bars.knobBefore = patch;
        bars.knobAfter = patch;
        skin.add("default-horizontal", bars);
        return skin;
    }

    private static com.badlogic.gdx.graphics.g2d.TextureRegion mockRegion;

    /**
     * Synthetic window panel with the real MenuTextures insets
     * (4px border, no inner padding). Null art makes every
     * inset zero, which hides inset-driven overflow (panes
     * sized to the full client height instead of the area
     * inside the panel/ring); containment tests should build
     * screens with this instead of null backgrounds.
     */
    public static FrameDrawable mockPanel() {
        FrameDrawable panel = new FrameDrawable(mockPieces(), Color.WHITE);
        panel.setScale(2f);
        panel.setBorderThickness(4f);
        return panel;
    }

    /** Synthetic thin inner ring with the real 2px insets. */
    public static FrameDrawable mockThinPanel() {
        FrameDrawable thin = new FrameDrawable(mockPieces(), Color.BLACK);
        thin.setBorderThickness(2f);
        return thin;
    }

    private static com.badlogic.gdx.graphics.g2d.TextureRegion[] mockPieces() {
        ensureGl();
        if (mockRegion == null) {
            mockRegion = new com.badlogic.gdx.graphics.g2d.TextureRegion(
                new com.badlogic.gdx.graphics.Texture(
                    new com.badlogic.gdx.graphics.Pixmap(2, 2,
                        com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888)));
        }
        com.badlogic.gdx.graphics.g2d.TextureRegion[] pieces =
            new com.badlogic.gdx.graphics.g2d.TextureRegion[9];
        java.util.Arrays.fill(pieces, mockRegion);
        return pieces;
    }

    /** Lay a screen out the way the game does on open/resize. Returns the stage for input tests. */
    public static com.badlogic.gdx.scenes.scene2d.Stage layout(UiScreen screen) {
        return layoutAt(screen, STAGE_W, STAGE_H);
    }

    /** Lay a screen out at an arbitrary stage size (containment checks). */
    public static com.badlogic.gdx.scenes.scene2d.Stage layoutAt(UiScreen screen, float width, float height) {
        ensureGl();
        screen.root().setSize(width, height);
        // Attach to a real stage so input events carry one, as in game.
        com.badlogic.gdx.utils.viewport.ScreenViewport viewport =
            new com.badlogic.gdx.utils.viewport.ScreenViewport();
        viewport.setWorldSize(width, height);
        com.badlogic.gdx.scenes.scene2d.Stage stage =
            new com.badlogic.gdx.scenes.scene2d.Stage(viewport, new NoOpBatch());
        stage.addActor(screen.root());
        try {
            screen.getClass().getMethod("onResize", float.class, float.class)
                .invoke(screen, width, height);
        } catch (NoSuchMethodException e) {
            // Screen does not recenter on resize; root size stands.
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("onResize failed for " + screen.getClass().getSimpleName(), e);
        }
        return stage;
    }

    public static List<Actor> all(Actor root) {
        List<Actor> out = new ArrayList<>();
        Deque<Actor> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            Actor actor = queue.removeFirst();
            out.add(actor);
            if (actor instanceof Group group) {
                for (Actor child : group.getChildren()) {
                    queue.addLast(child);
                }
            }
        }
        return out;
    }

    /** Batch that draws nothing; tests assert structure, not pixels. */
    public static final class NoOpBatch implements com.badlogic.gdx.graphics.g2d.Batch {
        private final Color color = new Color(Color.WHITE);
        private final com.badlogic.gdx.math.Matrix4 projection = new com.badlogic.gdx.math.Matrix4();
        private final com.badlogic.gdx.math.Matrix4 transform = new com.badlogic.gdx.math.Matrix4();

        @Override public void begin() { }
        @Override public void end() { }
        @Override public void setColor(Color tint) { color.set(tint); }
        @Override public void setColor(float r, float g, float b, float a) { color.set(r, g, b, a); }
        @Override public Color getColor() { return color; }
        @Override public void setPackedColor(float packedColor) { color.set((int) packedColor); }
        @Override public float getPackedColor() { return color.toFloatBits(); }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float x, float y, float originX,
                                   float originY, float width, float height, float scaleX, float scaleY,
                                   float rotation, int srcX, int srcY, int srcWidth, int srcHeight,
                                   boolean flipX, boolean flipY) { }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float x, float y, float width,
                                   float height, int srcX, int srcY, int srcWidth, int srcHeight,
                                   boolean flipX, boolean flipY) { }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float x, float y, int width,
                                   int height, int srcX, int srcY) { }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float x, float y, float originX,
                                   float originY, float width, float height, float scaleX, float scaleY) { }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float x, float y) { }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float x, float y, float width,
                                   float height) { }
        @Override public void draw(com.badlogic.gdx.graphics.Texture texture, float[] spriteVertices,
                                   int offset, int count) { }
        @Override public void draw(com.badlogic.gdx.graphics.g2d.TextureRegion region, float x, float y) { }
        @Override public void draw(com.badlogic.gdx.graphics.g2d.TextureRegion region, float x, float y,
                                   float width, float height) { }
        @Override public void draw(com.badlogic.gdx.graphics.g2d.TextureRegion region, float x, float y,
                                   float originX, float originY, float width, float height,
                                   float scaleX, float scaleY, float rotation) { }
        @Override public void draw(com.badlogic.gdx.graphics.g2d.TextureRegion region, float x, float y,
                                   float originX, float originY, float width, float height,
                                   float scaleX, float scaleY, float rotation, boolean flipX) { }
        @Override public void draw(com.badlogic.gdx.graphics.g2d.TextureRegion region, float x, float y,
                                   com.badlogic.gdx.math.Affine2 transform) { }
        @Override public void flush() { }
        @Override public void disableBlending() { }
        @Override public void enableBlending() { }
        @Override public void setBlendFunction(int srcFunc, int dstFunc) { }
        @Override public void setBlendFunctionSeparate(int srcFuncRGB, int dstFuncRGB,
                                                       int srcFuncAlpha, int dstFuncAlpha) { }
        @Override public int getBlendSrcFunc() { return 0; }
        @Override public int getBlendDstFunc() { return 0; }
        @Override public int getBlendSrcFuncAlpha() { return 0; }
        @Override public int getBlendDstFuncAlpha() { return 0; }
        @Override public com.badlogic.gdx.math.Matrix4 getProjectionMatrix() { return projection; }
        @Override public com.badlogic.gdx.math.Matrix4 getTransformMatrix() { return transform; }
        @Override public void setProjectionMatrix(com.badlogic.gdx.math.Matrix4 projection) {
            this.projection.set(projection);
        }
        @Override public void setTransformMatrix(com.badlogic.gdx.math.Matrix4 transform) {
            this.transform.set(transform);
        }
        @Override public void setShader(com.badlogic.gdx.graphics.glutils.ShaderProgram shader) { }
        @Override public com.badlogic.gdx.graphics.glutils.ShaderProgram getShader() { return null; }
        @Override public boolean isBlendingEnabled() { return false; }
        @Override public boolean isDrawing() { return false; }
        @Override public void dispose() { }
    }

    public static <T extends Actor> List<T> findAll(Actor root, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Actor actor : all(root)) {
            if (type.isInstance(actor)) {
                out.add(type.cast(actor));
            }
        }
        return out;
    }

    public static TextButton button(Actor root, String text) {
        TextButton found = null;
        for (TextButton candidate : findAll(root, TextButton.class)) {
            if (text.equals(String.valueOf(candidate.getText()))) {
                found = candidate;
                break;
            }
        }
        assertNotNull(found, "no button labelled '" + text + "'");
        return found;
    }

    public static boolean hasButton(Actor root, String text) {
        for (TextButton candidate : findAll(root, TextButton.class)) {
            if (text.equals(String.valueOf(candidate.getText()))) {
                return true;
            }
        }
        return false;
    }

    public static List<String> buttonTexts(Actor root) {
        List<String> out = new ArrayList<>();
        for (TextButton candidate : findAll(root, TextButton.class)) {
            out.add(String.valueOf(candidate.getText()));
        }
        return out;
    }

    /** Fire a change event: what a completed button click delivers. */
    public static void click(Actor actor) {
        actor.fire(new com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent());
    }

    /** Simulate a press-release pair on a grid cell actor. */
    public static void tap(Actor actor) {
        com.badlogic.gdx.scenes.scene2d.Stage stage = actor.getStage();
        com.badlogic.gdx.math.Vector2 center = actor.localToStageCoordinates(
            new com.badlogic.gdx.math.Vector2(actor.getWidth() / 2f, actor.getHeight() / 2f));
        com.badlogic.gdx.scenes.scene2d.InputEvent down =
            new com.badlogic.gdx.scenes.scene2d.InputEvent();
        down.setType(com.badlogic.gdx.scenes.scene2d.InputEvent.Type.touchDown);
        down.setButton(0);
        down.setStage(stage);
        down.setStageX(center.x);
        down.setStageY(center.y);
        actor.fire(down);
        com.badlogic.gdx.scenes.scene2d.InputEvent up =
            new com.badlogic.gdx.scenes.scene2d.InputEvent();
        up.setType(com.badlogic.gdx.scenes.scene2d.InputEvent.Type.touchUp);
        up.setButton(0);
        up.setStage(stage);
        up.setStageX(center.x);
        up.setStageY(center.y);
        actor.fire(up);
    }

    /**
     * Assert the actor is on screen: positive size, fully inside
     * the stage, and every ancestor visible.
     */
    public static void assertOnStage(Actor root, Actor actor, String what) {
        assertTrue(actor.getWidth() > 0f, what + ": zero width");
        assertTrue(actor.getHeight() > 0f, what + ": zero height");
        com.badlogic.gdx.math.Vector2 origin =
            actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2());
        assertTrue(origin.x >= -1f && origin.y >= -1f
                && origin.x + actor.getWidth() <= STAGE_W + 1f
                && origin.y + actor.getHeight() <= STAGE_H + 1f,
            what + ": outside stage at (" + origin.x + "," + origin.y + ") "
                + actor.getWidth() + "x" + actor.getHeight());
        for (Actor cursor = actor; cursor != null; cursor = cursor.getParent()) {
            assertTrue(cursor.isVisible(), what + ": hidden ancestor");
        }
    }

    public static void assertButtonsOnStage(UiScreen screen, String windowName, String... labels) {
        for (String label : labels) {
            TextButton button = button(screen.root(), label);
            assertOnStage(screen.root(), button, windowName + " button '" + label + "'");
        }
    }

    public static void assertTypePresent(UiScreen screen, Class<? extends Actor> type, String what) {
        assertFalse(findAll(screen.root(), type).isEmpty(), what + ": none found");
        for (Actor actor : findAll(screen.root(), type)) {
            assertOnStage(screen.root(), actor, what);
        }
    }

    /**
     * Assert every visible actor inside {@code window} stays inside
     * its parent and inside the window frame itself. Both bounds
     * shrink by the container background insets (table/window
     * backgrounds), so an element intruding into a container
     * border fails even when it stays inside the parent rect.
     * Scroll-pane content scrolls by design and stage-anchored
     * overlays (tooltip, title plate, count dialog) are exempt,
     * matching the inventory leak check this was lifted from.
     */
    public static void assertContained(Actor window, String what) {
        List<String> violations = new ArrayList<>();
        collectViolations(window, violations);
        collectWindowViolations(window, window, violations);
        assertTrue(violations.isEmpty(),
            what + " leaks:\n" + String.join("\n", violations));
    }

    public static void collectViolations(Actor actor, List<String> violations) {
        if (!actor.isVisible()) {
            return;
        }
        Actor parent = actor.getParent();
        if (parent != null && actor.getStage() != null) {
            // Scroll-pane content scrolls by design; overlays (tooltip,
            // count dialog) anchor to the stage, not their parent.
            boolean exempt = actor instanceof ScrollPane
                || parent instanceof ScrollPane
                || actor.getClass().getSimpleName().contains("ItemTooltip");
            if (!exempt && !isDescendantOfScrollPane(actor)) {
                com.badlogic.gdx.math.Vector2 a0 = actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(0, 0));
                com.badlogic.gdx.math.Vector2 a1 = actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(actor.getWidth(), actor.getHeight()));
                float minX = Math.min(a0.x, a1.x), maxX = Math.max(a0.x, a1.x);
                float minY = Math.min(a0.y, a1.y), maxY = Math.max(a0.y, a1.y);
                Group clip = nearestClippingAncestor(actor);
                if (clip != null) {
                    // Overflow inside a clipping group is paint-safe
                    // (split book-page fragments); the actor must
                    // still intersect the clip rect to be visible.
                    com.badlogic.gdx.math.Vector2 c0 = clip.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(0, 0));
                    com.badlogic.gdx.math.Vector2 c1 = clip.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(clip.getWidth(), clip.getHeight()));
                    float cMinX = Math.min(c0.x, c1.x), cMaxX = Math.max(c0.x, c1.x);
                    float cMinY = Math.min(c0.y, c1.y), cMaxY = Math.max(c0.y, c1.y);
                    if (maxX <= cMinX || minX >= cMaxX || maxY <= cMinY || minY >= cMaxY) {
                        violations.add(actor.getClass().getSimpleName()
                            + " [" + minX + "," + minY + " -> " + maxX + "," + maxY + "] outside clip rect "
                            + " [" + cMinX + "," + cMinY + " -> " + cMaxX + "," + cMaxY + "]");
                    }
                } else {
                    float[] in = backgroundInsets(parent);
                    com.badlogic.gdx.math.Vector2 p0 = parent.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(in[0], in[1]));
                    com.badlogic.gdx.math.Vector2 p1 = parent.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(parent.getWidth() - in[2], parent.getHeight() - in[3]));
                    float eps = 1.5f;
                    float pMinX = Math.min(p0.x, p1.x), pMaxX = Math.max(p0.x, p1.x);
                    float pMinY = Math.min(p0.y, p1.y), pMaxY = Math.max(p0.y, p1.y);
                    if (minX < pMinX - eps || maxX > pMaxX + eps || minY < pMinY - eps || maxY > pMaxY + eps) {
                        violations.add(actor.getClass().getSimpleName()
                            + " [" + minX + "," + minY + " -> " + maxX + "," + maxY + "] outside parent inner rect "
                            + parent.getClass().getSimpleName()
                            + " [" + pMinX + "," + pMinY + " -> " + pMaxX + "," + pMaxY + "]");
                    }
                }
            }
        }
        if (actor instanceof Group group) {
            for (Actor child : group.getChildren()) {
                collectViolations(child, violations);
            }
        }
    }

    public static void collectWindowViolations(Actor actor, Actor window, List<String> violations) {
        if (!actor.isVisible()) {
            return;
        }
        boolean exempt = actor.getClass().getSimpleName().contains("ItemTooltip")
            || actor.getClass().getSimpleName().contains("TitlePlate")
            || actor.getClass().getSimpleName().contains("CountDialog")
            || isDescendantOfScrollPane(actor)
            || nearestClippingAncestor(actor) != null;
        if (!exempt && actor != window) {
            com.badlogic.gdx.math.Vector2 a0 = actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(0, 0));
            com.badlogic.gdx.math.Vector2 a1 = actor.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(actor.getWidth(), actor.getHeight()));
            float[] win = backgroundInsets(window);
            com.badlogic.gdx.math.Vector2 w0 = window.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(win[0], win[1]));
            com.badlogic.gdx.math.Vector2 w1 = window.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(window.getWidth() - win[2], window.getHeight() - win[3]));
            float eps = 1.5f;
            if (Math.min(a0.x, a1.x) < Math.min(w0.x, w1.x) - eps
                    || Math.max(a0.x, a1.x) > Math.max(w0.x, w1.x) + eps
                    || Math.min(a0.y, a1.y) < Math.min(w0.y, w1.y) - eps
                    || Math.max(a0.y, a1.y) > Math.max(w0.y, w1.y) + eps) {
                violations.add("WINDOW " + actor.getClass().getSimpleName()
                    + " [" + Math.min(a0.x, a1.x) + "," + Math.min(a0.y, a1.y)
                    + " -> " + Math.max(a0.x, a1.x) + "," + Math.max(a0.y, a1.y) + "] outside window inner rect "
                    + " [" + Math.min(w0.x, w1.x) + "," + Math.min(w0.y, w1.y)
                    + " -> " + Math.max(w0.x, w1.x) + "," + Math.max(w0.y, w1.y) + "]");
            }
        }
        if (actor instanceof Group group) {
            for (Actor child : group.getChildren()) {
                collectWindowViolations(child, window, violations);
            }
        }
    }

    /**
     * Background insets [left, bottom, right, top] of a table (or
     * window) background drawable, else zeros. Insets that would
     * invert the rect (degenerate tiny containers) fall back to
     * zeros so the full-rect check still applies.
     */
    private static float[] backgroundInsets(Actor actor) {
        if (actor instanceof com.badlogic.gdx.scenes.scene2d.ui.Table table) {
            com.badlogic.gdx.scenes.scene2d.utils.Drawable bg = table.getBackground();
            if (bg != null) {
                float left = bg.getLeftWidth(), bottom = bg.getBottomHeight();
                float right = bg.getRightWidth(), top = bg.getTopHeight();
                if (left + right < actor.getWidth() && bottom + top < actor.getHeight()) {
                    return new float[] {left, bottom, right, top};
                }
            }
        }
        return new float[] {0f, 0f, 0f, 0f};
    }

    /** Nearest ClippedGroup ancestor (scissor-clipped), or null. */
    private static Group nearestClippingAncestor(Actor actor) {
        Actor p = actor.getParent();
        while (p != null) {
            if (p instanceof ClippedGroup group) {
                return group;
            }
            p = p.getParent();
        }
        return null;
    }

    private static boolean isDescendantOfScrollPane(Actor actor) {
        Actor p = actor.getParent();
        while (p != null) {
            if (p instanceof ScrollPane) {
                return true;
            }
            p = p.getParent();
        }
        return false;
    }

    /** Reflective read of a screen's {@code window} table field. */
    public static Actor windowOf(Object screen) {
        try {
            java.lang.reflect.Field f = screen.getClass().getDeclaredField("window");
            f.setAccessible(true);
            return (Actor) f.get(screen);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("no window field on " + screen.getClass().getSimpleName(), e);
        }
    }

}
