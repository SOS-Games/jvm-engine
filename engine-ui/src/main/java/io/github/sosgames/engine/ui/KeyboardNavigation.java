package io.github.sosgames.engine.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Group;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.List;

/**
 * Keyboard focus rect-list core (OpenMW keyboardnavigation.cpp).
 * Pure switchFocus over RectEntry floats: the headless-testable
 * core, no actors or stage. The C++ candidate is the neighbour
 * by list index only (index +/- 1, then clamped or wrapped); the
 * vertical/horizontal dominance test can still reject it. That
 * list-order quirk is kept exactly. The Scene2D actor layer
 * below collects focusable actors and drives stage focus.
 */
public final class KeyboardNavigation {

    /** Direction set of keyboardnavigation.cpp:159-167 (anonymous enum). */
    public enum Direction {
        LEFT, UP, RIGHT, DOWN, NEXT, PREV
    }

    /**
     * One focusable rect in screen terms: left/top are the leading
     * edges OpenMW compares (MyGUI top grows downward; the actor
     * layer negates stage Y so the same signs hold). Width/height
     * are carried for callers but the dominance rules use only
     * left/top differences, as in OpenMW.
     */
    public record RectEntry(float left, float top, float width, float height,
            boolean button, boolean acceptTab) {
    }

    // OpenMW mwgui/keyboardnavigation.cpp:202-267 @ f4bec41
    /**
     * Pure switchFocus over a rect list. Returns the new focus
     * index, or -1 when OpenMW returns false. focusIndex -1 means
     * nothing focused. A clamped NEXT/PREV that lands back on the
     * current index still returns that index (OpenMW sets focus to
     * the same widget and returns true); directional moves onto
     * the current index are rejected by the dominance test.
     */
    public static int switchFocus(List<RectEntry> widgets, int focusIndex,
            Direction direction, boolean wrap) {
        boolean isCycle = direction == Direction.NEXT || direction == Direction.PREV;
        if (focusIndex >= 0 && focusIndex < widgets.size()) {
            RectEntry focus = widgets.get(focusIndex);
            if (!focus.button() && !isCycle) {
                return -1;
            }
            if (isCycle && focus.acceptTab()) {
                return -1;
            }
        }
        if ((focusIndex < 0 || focusIndex >= widgets.size()) && isCycle) {
            return selectFirstWidget(widgets);
        }
        if (focusIndex < 0 || focusIndex >= widgets.size()) {
            return -1;
        }
        if (widgets.isEmpty()) {
            return -1;
        }
        RectEntry focus = widgets.get(focusIndex);
        boolean forward = direction == Direction.NEXT || direction == Direction.RIGHT
                || direction == Direction.DOWN;
        int index = forward ? focusIndex + 1 : focusIndex - 1;
        if (wrap) {
            index = Math.floorMod(index, widgets.size());
        } else {
            index = Math.max(0, Math.min(index, widgets.size() - 1));
        }
        RectEntry next = widgets.get(index);
        float vertdiff = next.top() - focus.top();
        float horizdiff = next.left() - focus.left();
        boolean isVertical = Math.abs(vertdiff) > Math.abs(horizdiff);
        switch (direction) {
            case RIGHT:
                if (horizdiff <= 0 || isVertical) {
                    return -1;
                }
                break;
            case LEFT:
                if (horizdiff >= 0 || isVertical) {
                    return -1;
                }
                break;
            case DOWN:
                if (vertdiff <= 0 || !isVertical) {
                    return -1;
                }
                break;
            case UP:
                if (vertdiff >= 0 || !isVertical) {
                    return -1;
                }
                break;
            default:
                break;
        }
        return index;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:269-284 @ f4bec41 (list form)
    /** First-widget fallback: index 0, or -1 when the list is empty. */
    public static int selectFirstWidget(List<RectEntry> widgets) {
        return widgets.isEmpty() ? -1 : 0;
    }

    private final Map<Integer, Actor> savedFocus = new HashMap<>();
    private Actor currentFocus;
    private com.badlogic.gdx.scenes.scene2d.Stage focusStage;
    private Actor modalWindow;
    private Actor root;
    private boolean enabled = true;
    private BooleanSupplier guiMode = () -> true;

    public KeyboardNavigation() {
    }

    /** Collection root when no modal window and no current focus exist. */
    public void setRoot(Actor root) {
        this.root = root;
    }

    public Actor getCurrentFocus() {
        return currentFocus;
    }

    /** Integrator gate: OpenMW checks isGuiMode() before switching. */
    public void setGuiModeChecker(BooleanSupplier guiMode) {
        this.guiMode = guiMode == null ? () -> true : guiMode;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:149-152 @ f4bec41
    public void setModalWindow(Actor window) {
        modalWindow = window;
    }

    public Actor getModalWindow() {
        return modalWindow;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:154-157 @ f4bec41
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:16-20 @ f4bec41
    /** Inherited visible/enabled walk; Java has no Window widgets to exclude. */
    public static boolean shouldAcceptKeyFocus(Actor actor) {
        if (actor == null) {
            return false;
        }
        for (Actor a = actor; a != null; a = a.getParent()) {
            if (!a.isVisible() || a.getTouchable() == Touchable.disabled) {
                return false;
            }
            if (a instanceof Button button && button.isDisabled()) {
                return false;
            }
        }
        return true;
    }

    private static boolean needsKeyFocus(Actor actor) {
        return actor instanceof Button || actor instanceof TextField;
    }

    private static boolean isButton(Actor actor) {
        return actor instanceof Button;
    }

    private static boolean acceptsTab(Actor actor) {
        Object user = actor.getUserObject();
        if (user instanceof Boolean b) {
            return b;
        }
        return user instanceof String s && "true".equalsIgnoreCase(s);
    }

    // OpenMW mwgui/keyboardnavigation.cpp:23-41 @ f4bec41
    /**
     * Collects focusable actors under parent, depth-first in child
     * order. Invisible or untouchable subtrees are pruned, a
     * focusable actor is added without descending into it, and
     * other actors are descended into.
     */
    public static List<Actor> collectKeyFocusWidgets(Actor parent) {
        List<Actor> results = new ArrayList<>();
        if (parent == null) {
            return results;
        }
        collectKeyFocusWidgets(parent, results);
        return results;
    }

    private static void collectKeyFocusWidgets(Actor parent, List<Actor> results) {
        if (!parent.isVisible() || parent.getTouchable() == Touchable.disabled) {
            return;
        }
        if (!(parent instanceof Group group)) {
            return;
        }
        for (Actor child : group.getChildren()) {
            if (!child.isVisible() || child.getTouchable() == Touchable.disabled) {
                continue;
            }
            if (needsKeyFocus(child) && shouldAcceptKeyFocus(child)) {
                results.add(child);
            } else {
                collectKeyFocusWidgets(child, results);
            }
        }
    }

    // OpenMW mwgui/keyboardnavigation.cpp:63-74 @ f4bec41
    /** Saves stage focus if acceptable, else the tracked focus; a miss keeps any old entry. */
    public void saveFocus(int mode) {
        Actor focus = stageKeyboardFocus();
        if (shouldAcceptKeyFocus(focus)) {
            savedFocus.put(mode, focus);
        } else if (shouldAcceptKeyFocus(currentFocus)) {
            savedFocus.put(mode, currentFocus);
        }
    }

    // OpenMW mwgui/keyboardnavigation.cpp:76-85 @ f4bec41
    public void restoreFocus(int mode) {
        Actor widget = savedFocus.get(mode);
        if (widget != null && shouldAcceptKeyFocus(widget)) {
            applyFocus(widget);
        }
    }

    // OpenMW mwgui/keyboardnavigation.cpp:87-94 @ f4bec41 (integrator calls on removal)
    /** Java analogue of the MyGUI unlinker callback: forget a removed actor everywhere. */
    public void notifyWidgetRemoved(Actor widget) {
        savedFocus.replaceAll((mode, saved) -> saved == widget ? null : saved);
        savedFocus.values().removeIf(java.util.Objects::isNull);
        if (widget == currentFocus) {
            currentFocus = null;
        }
    }

    // OpenMW mwgui/keyboardnavigation.cpp:96-101 @ f4bec41
    private static boolean isRootParent(Actor widget, Actor root) {
        Actor w = widget;
        while (w != null && w.getParent() != null) {
            w = w.getParent();
        }
        return w == root;
    }

    private static Actor topAncestor(Actor widget) {
        Actor w = widget;
        while (w != null && w.getParent() != null) {
            w = w.getParent();
        }
        return w;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:103-133 @ f4bec41
    /**
     * Per-frame focus sync: clears focus outside gui mode, restores
     * the tracked focus when the stage focus was wrongly reset
     * under the modal window, then tracks the stage focus.
     */
    public void onFrame() {
        if (!enabled) {
            return;
        }
        Actor stageFocus = stageKeyboardFocus();
        if (!guiMode.getAsBoolean()) {
            if (stageFocus != null && stageFocus.getStage() != null) {
                stageFocus.getStage().setKeyboardFocus(null);
            }
            currentFocus = null;
            return;
        }
        if (stageFocus == currentFocus) {
            return;
        }
        if (!shouldAcceptKeyFocus(stageFocus) && shouldAcceptKeyFocus(currentFocus)
                && (modalWindow == null || isRootParent(currentFocus, modalWindow))) {
            applyFocus(currentFocus);
            stageFocus = currentFocus;
        }
        if (stageFocus != currentFocus) {
            currentFocus = stageFocus;
        }
    }

    // OpenMW mwgui/keyboardnavigation.cpp:135-147 @ f4bec41
    public void setDefaultFocus(Actor window, Actor defaultFocus) {
        Actor focus = stageKeyboardFocus();
        if (focus == null && defaultFocus != null && defaultFocus.getStage() != null) {
            focus = defaultFocus.getStage().getKeyboardFocus();
        }
        if (focus == null || !shouldAcceptKeyFocus(focus)) {
            applyFocus(defaultFocus);
        } else if (window != null && !isRootParent(focus, window)) {
            applyFocus(defaultFocus);
        }
    }

    private void applyFocus(Actor actor) {
        currentFocus = actor;
        if (actor != null && actor.getStage() != null) {
            focusStage = actor.getStage();
            focusStage.setKeyboardFocus(actor);
        }
    }

    private Actor stageKeyboardFocus() {
        if (currentFocus != null && currentFocus.getStage() != null) {
            return currentFocus.getStage().getKeyboardFocus();
        }
        return focusStage != null ? focusStage.getKeyboardFocus() : null;
    }

    private Actor stageFocusActor() {
        Actor stageFocus = stageKeyboardFocus();
        return stageFocus != null ? stageFocus : currentFocus;
    }

    private Actor collectionRoot() {
        if (modalWindow != null) {
            return modalWindow;
        }
        Actor focus = stageFocusActor();
        if (focus != null) {
            return topAncestor(focus);
        }
        return root;
    }

    private static RectEntry toRect(Actor actor) {
        Vector2 origin = actor.localToStageCoordinates(new Vector2(0f, 0f));
        // MyGUI top grows downward; stage Y grows upward, so negate.
        return new RectEntry(origin.x, -(origin.y + actor.getHeight()),
                actor.getWidth(), actor.getHeight(), isButton(actor), acceptsTab(actor));
    }

    // OpenMW mwgui/keyboardnavigation.cpp:202-267 @ f4bec41 (actor form)
    private boolean switchFocus(Direction direction, boolean wrap) {
        if (!guiMode.getAsBoolean()) {
            return false;
        }
        boolean isCycle = direction == Direction.NEXT || direction == Direction.PREV;
        Actor focus = stageFocusActor();
        if ((focus == null || !needsKeyFocus(focus)) && isCycle) {
            return selectFirstWidget();
        }
        if (focus == null) {
            return false;
        }
        Actor windowRoot = collectionRoot();
        if (windowRoot == null) {
            return false;
        }
        List<Actor> actors = collectKeyFocusWidgets(windowRoot);
        if (actors.isEmpty()) {
            return false;
        }
        int focusIndex = actors.indexOf(focus);
        if (focusIndex < 0) {
            return isCycle && selectFirstWidget();
        }
        List<RectEntry> rects = new ArrayList<>(actors.size());
        for (Actor actor : actors) {
            rects.add(toRect(actor));
        }
        int next = switchFocus(rects, focusIndex, direction, wrap);
        if (next < 0) {
            return false;
        }
        applyFocus(actors.get(next));
        return true;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:269-284 @ f4bec41 (actor form)
    public boolean selectFirstWidget() {
        Actor windowRoot = collectionRoot();
        if (windowRoot == null) {
            return false;
        }
        List<Actor> actors = collectKeyFocusWidgets(windowRoot);
        if (actors.isEmpty()) {
            return false;
        }
        applyFocus(actors.get(0));
        return true;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:286-299 @ f4bec41
    /**
     * Activates the focused button by firing a ChangeEvent, which
     * is how this codebase's screens listen for button clicks.
     * Repeat suppression on activation keys lives in injectKeyPress.
     */
    public boolean accept() {
        Actor focus = stageFocusActor();
        if (focus == null) {
            return false;
        }
        if (focus instanceof Button button && !button.isDisabled()) {
            button.fire(new ChangeListener.ChangeEvent());
            return true;
        }
        return false;
    }

    // OpenMW mwgui/keyboardnavigation.cpp:169-200 @ f4bec41
    /**
     * Maps one key press. Arrows switch without wrap, Tab cycles
     * with wrap (shift = previous), Enter/Space accept. A repeated
     * activation key is handled but suppressed; OpenMW also
     * injects a key release to clear repeat state, which has no
     * libGDX counterpart here. The text argument of the C++
     * signature is unused there and omitted here.
     */
    public boolean injectKeyPress(int keycode, boolean shiftPressed, boolean repeat) {
        if (!enabled) {
            return false;
        }
        switch (keycode) {
            case Input.Keys.LEFT:
                return switchFocus(Direction.LEFT, false);
            case Input.Keys.RIGHT:
                return switchFocus(Direction.RIGHT, false);
            case Input.Keys.UP:
                return switchFocus(Direction.UP, false);
            case Input.Keys.DOWN:
                return switchFocus(Direction.DOWN, false);
            case Input.Keys.TAB:
                return switchFocus(shiftPressed ? Direction.PREV : Direction.NEXT, true);
            case Input.Keys.ENTER:
            case Input.Keys.NUMPAD_ENTER:
            case Input.Keys.SPACE:
                if (repeat) {
                    return true;
                }
                return accept();
            default:
                return false;
        }
    }
}
