package io.github.sosgames.engine.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Screen stack over one container (the stage in the app). The base
 * actor (the debug overlay) always sits at the bottom. Modal screens
 * stack above it; while one is open the camera must not take input,
 * which the app checks through {@link #modalOpen()}.
 */
public final class UiStack {
    private final Group container;
    private final Actor base;
    private final Deque<UiScreen> modal = new ArrayDeque<>();
    /** Always-on-top layer for drag ghosts and tooltips (above every modal). */
    private final Group topLayer = new Group();
    /** Layer holding retained (pinnable) screens below every modal. */
    private final Group pinnedLayer = new Group();
    /** Retained screens by name, shown in the pinned layer after pop. */
    private final Map<String, UiScreen> retained = new LinkedHashMap<>();
    /** Keyboard focus to restore when each screen leaves the stack. */
    private final Map<UiScreen, Actor> savedFocus = new IdentityHashMap<>();
    /** Optional per-push resize dispatch (concrete onResize lives on screens). */
    private java.util.function.Consumer<UiScreen> resizeDispatch;
    /** Keyboard focus navigation over the top modal (keyboardnavigation.cpp). */
    private final KeyboardNavigation keyboardNavigation = new KeyboardNavigation();

    public UiStack(Group container, Actor base) {
        this.container = container;
        this.base = base;
        if (base != null && base.getParent() != container) {
            container.addActor(base);
        }
        container.addActor(pinnedLayer);
        container.addActor(topLayer);
        keyboardNavigation.setGuiModeChecker(() -> !modal.isEmpty());
    }

    /** The always-on-top layer above all modal screens. */
    public Group topLayer() {
        return topLayer;
    }

    /** Hook called after every push so the app can lay the screen out. */
    public void setResizeDispatch(java.util.function.Consumer<UiScreen> dispatch) {
        this.resizeDispatch = dispatch;
    }

    public void push(UiScreen screen) {
        if (screen == null || screen.root() == null) {
            return;
        }
        retained.values().removeIf(s -> s == screen);
        // Batch-next19 slice 1: a re-pushed retained screen is a modal
        // again, so undo the game-mode inertness retain() applied.
        screen.root().setTouchable(Touchable.enabled);
        saveFocus(screen);
        modal.push(screen);
        screen.root().setVisible(true);
        container.addActor(screen.root());
        topLayer.toFront();
        screen.onEnter();
        if (resizeDispatch != null) {
            resizeDispatch.accept(screen);
        }
        syncKeyboardModal();
        releaseCursor();
    }

    /**
     * Pop the top modal screen. Returns its name, or null when none was
     * open or the top screen vetoed the exit ({@link UiScreen#canExit()}).
     */
    public String pop() {
        UiScreen top = modal.peek();
        if (top == null || !top.canExit()) {
            return null;
        }
        modal.poll();
        if (top.isPinned()) {
            retain(top);
        } else {
            detach(top);
        }
        return top.name();
    }

    /** Keep a pinned screen shown in the pinned layer instead of detaching (no onExit). */
    private void retain(UiScreen screen) {
        pinnedLayer.addActor(screen.root());
        retained.put(screen.name(), screen);
        // Batch-next19 slice 1: in game mode pinned windows stay visible
        // but non-interactive behind the InputBlocker
        // (windowmanagerimp.cpp:655, :677-683 @ f4bec41) with the cursor
        // hidden (:660) and key focus cleared (:662-663). Java has no
        // InputBlocker, so disable hit-testing on the retained root and
        // release keyboard focus held inside it; push re-enables both.
        // The catchCursor below stays: mouse-look owns the caught cursor.
        screen.root().setTouchable(Touchable.disabled);
        releaseRetainedFocus(screen);
        syncKeyboardModal();
        if (modal.isEmpty()) {
            catchCursor();
        }
    }

    /** Release keyboard focus held inside a just-retained root (saved for detach). */
    private void releaseRetainedFocus(UiScreen screen) {
        var stage = screen.root().getStage();
        if (stage == null) {
            return;
        }
        Actor focus = stage.getKeyboardFocus();
        if (focus == null) {
            return;
        }
        for (Actor a = focus; a != null; a = a.getParent()) {
            if (a == screen.root()) {
                savedFocus.put(screen, focus);
                stage.setKeyboardFocus(null);
                return;
            }
        }
    }

    /** Whether a screen is currently retained in the pinned layer. */
    public boolean isRetained(String name) {
        return name != null && retained.containsKey(name);
    }

    /**
     * Batch-next19 slice 2: retain a never-pushed screen at boot from a
     * persisted pin (updatePinnedWindows, windowmanagerimp.cpp:2214-2241
     * @ f4bec41). No onEnter (the screen was never opened) and no cursor
     * catch (the load/chargen flow owns cursor state); the root starts
     * visible but touchable-disabled like a popped-retained screen, and
     * the resize dispatch lays it out once. Null screen/root, an
     * already-retained same instance, and a currently-modal screen are
     * no-ops.
     */
    public void retainRestored(UiScreen screen) {
        if (screen == null || screen.root() == null) {
            return;
        }
        if (retained.get(screen.name()) == screen || modal.contains(screen)) {
            return;
        }
        pinnedLayer.addActor(screen.root());
        screen.root().setVisible(true);
        screen.root().setTouchable(Touchable.disabled);
        retained.put(screen.name(), screen);
        if (resizeDispatch != null) {
            resizeDispatch.accept(screen);
        }
    }

    /** Detach a retained screen (unpin cleanup); unknown/null names are no-ops. */
    public void removePinned(String name) {
        if (name == null) {
            return;
        }
        UiScreen screen = retained.remove(name);
        if (screen != null) {
            detach(screen);
        }
    }

    /** Pop the top modal screen ignoring its exit veto. */
    public String forcePop() {
        UiScreen top = modal.poll();
        if (top == null) {
            return null;
        }
        detach(top);
        return top.name();
    }

    private void detach(UiScreen screen) {
        if (retained.get(screen.name()) == screen) {
            retained.remove(screen.name());
        }
        screen.root().remove();
        screen.onExit();
        restoreFocus(screen);
        syncKeyboardModal();
        if (modal.isEmpty()) {
            catchCursor();
        }
    }

    /** Point keyboard navigation at the current top modal and focus its first widget. */
    private void syncKeyboardModal() {
        UiScreen top = modal.peek();
        keyboardNavigation.setModalWindow(top == null ? null : top.root());
        if (top != null) {
            java.util.List<Actor> focusables = KeyboardNavigation.collectKeyFocusWidgets(top.root());
            if (!focusables.isEmpty()) {
                keyboardNavigation.setDefaultFocus(top.root(), focusables.get(0));
            }
        }
    }

    /**
     * One navigation key (arrows/Tab move, Enter/Space accept) for
     * the top modal. Returns false with no modal open, and for
     * non-Tab keys while a text field holds focus (caret keys stay
     * with the field). The app calls this from its key handler
     * before gameplay keys.
     */
    public boolean handleNavigationKey(int keycode, boolean shiftPressed) {
        UiScreen top = modal.peek();
        if (top == null) {
            return false;
        }
        Actor stageFocus = top.root().getStage() != null
            ? top.root().getStage().getKeyboardFocus()
            : keyboardNavigation.getCurrentFocus();
        if (stageFocus instanceof TextField && keycode != com.badlogic.gdx.Input.Keys.TAB) {
            return false;
        }
        return keyboardNavigation.injectKeyPress(keycode, shiftPressed, false);
    }

    /** Whether a modal screen with this name is anywhere in the stack. */
    public boolean containsMode(String name) {
        if (name == null) {
            return false;
        }
        for (UiScreen screen : modal) {
            if (name.equals(screen.name())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Remove the topmost screen with this name, wherever it sits.
     * Returns its name, or null when no such screen is open.
     */
    public String removeMode(String name) {
        if (name == null) {
            return null;
        }
        Iterator<UiScreen> it = modal.iterator();
        while (it.hasNext()) {
            UiScreen screen = it.next();
            if (name.equals(screen.name())) {
                it.remove();
                detach(screen);
                return screen.name();
            }
        }
        return null;
    }

    /** The top modal screen, or null when only the base overlay shows. */
    public UiScreen topScreen() {
        return modal.peek();
    }

    /**
     * Snapshot of stacked screens: modal screens bottom-to-top,
     * then retained (pinned) screens in retain order. For debug
     * reporting; the returned list is a copy.
     */
    public List<UiScreen> screens() {
        List<UiScreen> out = new ArrayList<>(modal.size() + retained.size());
        Iterator<UiScreen> it = modal.descendingIterator();
        while (it.hasNext()) {
            out.add(it.next());
        }
        out.addAll(retained.values());
        return out;
    }

    /**
     * Forward one frame tick to the top modal screen, if any, and to
     * every retained screen. Batch-next19 slice 2: also derive the
     * pinned layer's visibility here — pinned windows show in game
     * mode only and hide under any GUI mode (windowmanagerimp.cpp:
     * 677-683 pinned shown, :694-702 force-hidden @ f4bec41). Batch
     * next20 slice 3: inventory mode co-shows them beside the
     * inventory (eff gate, :708-718); the top-only check is faithful
     * (upstream getMode() is the mode-stack back), with the known
     * divergence that a window pushed above inventory hides siblings
     * where upstream would co-show (non-composite Java model).
     * Retained roots stay touchable-disabled beside the modal —
     * visibility parity only; interactivity belongs to the deferred
     * shown/allowed model. Batch-next21 slice 3: per-pane [Windows]
     * hidden derive beside the inventory only — game mode ignores
     * hidden (:677-683), so a hidden pane can never brick out of
     * sight; under a non-inventory modal the layer hides and the
     * root flag is moot. Boot seeding from cfg landed in batch
     * next22 slice 2 (each screen seeds beside its pin load).
     */
    public void onFrame(float dt) {
        keyboardNavigation.onFrame();
        UiScreen top = modal.peek();
        boolean invTop = top != null && "inventory".equals(top.name());
        pinnedLayer.setVisible(modal.isEmpty() || invTop);
        if (top != null) {
            top.onFrame(dt);
        }
        for (UiScreen screen : retained.values()) {
            screen.root().setVisible(!invTop || !screen.isHidden());
            screen.onFrame(dt);
        }
    }

    /**
     * Batch-next21 slice 3: flip one screen's [Windows] hidden flag
     * (windowmanagerimp.cpp:1709-1719 @ f4bec41); the onFrame derive
     * applies it next frame. Null is a no-op.
     */
    public void toggleVisible(UiScreen screen) {
        if (screen != null) {
            screen.setHidden(!screen.isHidden());
        }
    }

    /** True while a text field holds keyboard focus (typing owns the keys). */
    public boolean textFieldFocused() {
        var stage = container.getStage();
        return stage != null && stage.getKeyboardFocus() instanceof TextField;
    }

    private void saveFocus(UiScreen screen) {
        var stage = screen.root().getStage();
        if (stage != null) {
            savedFocus.put(screen, stage.getKeyboardFocus());
        }
    }

    private void restoreFocus(UiScreen screen) {
        Actor saved = savedFocus.remove(screen);
        if (saved == null) {
            return;
        }
        var stage = saved.getStage();
        if (stage != null) {
            stage.setKeyboardFocus(saved);
        }
    }

    /** Esc closes the top screen first. True when a screen took the key. */
    public boolean handleEscape() {
        return pop() != null;
    }

    public boolean modalOpen() {
        return !modal.isEmpty();
    }

    /** True when the screen is on the modal stack or shown as a retained pin. */
    public boolean isShown(UiScreen screen) {
        if (screen == null) {
            return false;
        }
        if (modal.contains(screen)) {
            return true;
        }
        return retained.get(screen.name()) == screen && pinnedLayer.isVisible() && !screen.isHidden();
    }

    public int depth() {
        return modal.size();
    }

    /** Name of the top modal screen, or "-" when only the base overlay shows. */
    public String currentName() {
        UiScreen top = modal.peek();
        return top == null ? "-" : top.name();
    }

    /** Back to the camera when the last modal closes: no extra click needed. */
    private void catchCursor() {
        try {
            if (Gdx.input != null) {
                Gdx.input.setCursorCatched(true);
            }
        } catch (RuntimeException e) {
            // Headless or no window yet: nothing to catch.
        }
    }

    private void releaseCursor() {
        try {
            if (Gdx.input != null) {
                Gdx.input.setCursorCatched(false);
            }
        } catch (RuntimeException e) {
            // Headless or no window yet: no cursor to release.
        }
    }
}
