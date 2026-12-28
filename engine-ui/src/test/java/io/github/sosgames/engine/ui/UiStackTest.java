package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.PinState;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Slice 2 (Area B) of batch-next17, appended: pinnable map window --
 * stack retention for a pinned screen.
 *
 * <p>Upstream anchors @ f4bec41: apps/openmw/mwgui/windowpinnablebase.cpp:17-30
 * (left-button press flips mPinned, swaps PinDown/PinUp skin, calls
 * onPinToggled(); setPinned at :32-36 routes through the same press path);
 * apps/openmw/mwgui/mapwindow.cpp:1267-1272 (onPinToggled persists mMapPin
 * and flips minimap visibility -- vacuous here, no HUD minimap exists);
 * apps/openmw/mwgui/windowmanagerimp.cpp:674-683 (in game mode, pinned
 * windows stay visible -- the retention analogue pinned below).
 *
 * <p>Parent-owned wiring (this append mirrors it, never claims it exists):
 * UiScreen gains {@code public boolean isPinned()} defaulting false beside
 * canExit()/onEnter()/onExit() (ui/UiScreen.java:42-57 today); UiStack gains
 * a pinnedLayer Group created in the ctor (ui/UiStack.java:31-38 today) and
 * added to the container after base, below topLayer, a retention branch in
 * pop() (:70-78 today: poll the modal, reparent the root into pinnedLayer
 * visible, skip onExit() and focus restore, still catchCursor() when the
 * modal empties), forcePop() (:81-88 today) always detaching, push()
 * (:50-64 today) reparenting a retained root back to the container, plus
 * {@code boolean isRetained(String)} and {@code void removePinned(String)}
 * (detach + onExit() + focus restore; unknown/null name is a no-op).
 * MapScreen's pinState field, pin button, and setSettingsStore loadPin
 * wiring, MenuTextures.pinUp()/pinDown(), and the JvmMwApp toggle callback
 * (saveSettingsUser flush + removePinned("map") on unpin) are parent-owned
 * GL-manual halves, not exercised here. This test therefore does not
 * compile until the parent adds isPinned/isRetained/removePinned.
 *
 * <p>Limitation: bare-Group construction only (precedent above), no Stage,
 * GL, DDS art, or MapScreen instance. Cursor catch/release is unobservable
 * headless (Gdx.input null-guarded at ui/UiStack.java:189-207) and stays
 * GL-manual with the pin button skin flip, window drag, settings flush,
 * and the frozen retained-map data feed.
 *
 * <p>Slice 1 (Area A) of batch-next19, appended: retained inertness --
 * a pinned pop makes the retained root non-interactive, and a re-push
 * restores interactivity. Upstream anchors @ f4bec41:
 * apps/openmw/mwgui/windowmanagerimp.cpp:651-663 (game mode at :651;
 * InputBlocker visible in game mode at :655; cursor hidden at :660;
 * setKeyFocusWidget(nullptr) at :662-663) and :674-683 (in game mode
 * pinned windows stay visible at :677-683, behind the blocker);
 * apps/openmw/mwgui/windowpinnablebase.cpp:11-36 (pin button skin
 * widget at :11-14, left-press toggle at :17-30, setPinned through
 * the press path at :32-36). Java has no InputBlocker analogue.
 *
 * <p>Parent-owned wiring (this append mirrors it, never claims it
 * exists): UiStack.retain (ui/UiStack.java:92-98 today) gains, after
 * retained.put, root().setTouchable(Touchable.disabled) plus release
 * of keyboard focus held inside the retained root (savedFocus +
 * stage.setKeyboardFocus(null), mirroring saveFocus at
 * ui/UiStack.java:190-195 and upstream :662-663); the catchCursor()
 * call when the modal empties stays byte-identical. UiStack.push
 * (:56-71 today) gains root().setTouchable(Touchable.enabled) beside
 * the retained removal at :60. detach (:126-136 today) is untouched.
 * The CharacterScreen/SpellListScreen/InventoryWindow pin wiring and
 * the three JvmMwApp ctor/callback sites are parent-owned GL-manual
 * halves, not exercised here; PinState toggle/listener/skin semantics
 * are already pinned in PinStateTest. This append does not pass
 * until the parent lands the two touchable lines (pop/push calls
 * themselves already exist, so it compiles and fails the disabled
 * assertion before landing).
 *
 * <p>Limitation: bare-Group construction only, no Stage/GL. Cursor
 * catch/release, keyboard-focus release (needs a Stage holding a
 * focus actor inside the root), subtree hit propagation of the
 * disabled root (Group.hit), and all three screens' button/relayout
 * wiring (needs a Skin plus textures) stay GL-manual, as in the
 * next17 paragraph above.
 */
class UiStackTest {
    @Test
    void pushPopAndEscapeOrder() {
        Group container = new Group();
        Group base = new Group();
        UiStack stack = new UiStack(container, base);
        assertEquals("-", stack.currentName());
        assertFalse(stack.modalOpen());
        assertNull(stack.pop());
        assertFalse(stack.handleEscape());

        UiScreen first = new UiScreen("first", new Group());
        UiScreen second = new UiScreen("second", new Group());
        stack.push(first);
        stack.push(second);
        assertTrue(stack.modalOpen());
        assertEquals(2, stack.depth());
        assertEquals("second", stack.currentName());
        assertEquals(first.root().getParent(), container);
        assertEquals(second.root().getParent(), container);

        assertTrue(stack.handleEscape());
        assertEquals("first", stack.currentName());
        assertNull(second.root().getParent());
        assertEquals("first", stack.pop());
        assertFalse(stack.modalOpen());
        assertEquals(container, base.getParent());
    }

    @Test
    void enterAndExitFireOncePerPushPop() {
        boolean[] flags = {false, false};
        UiScreen screen = new UiScreen("x", new Group()) {
            @Override
            public void onEnter() {
                flags[0] = true;
            }

            @Override
            public void onExit() {
                flags[1] = true;
            }
        };
        UiStack stack = new UiStack(new Group(), new Group());
        stack.push(screen);
        assertTrue(flags[0]);
        assertFalse(flags[1]);
        stack.pop();
        assertTrue(flags[1]);
    }

    // --- Slice 2 (batch-next17) pinned retention, appended. ---

    private static final class CountingScreen extends UiScreen {
        boolean pinned;
        boolean exitAllowed = true;
        int enters;
        int exits;

        CountingScreen(String name, boolean pinned) {
            super(name, new Group());
            this.pinned = pinned;
        }

        @Override
        public boolean isPinned() {
            return pinned;
        }

        @Override
        public boolean canExit() {
            return exitAllowed;
        }

        @Override
        public void onEnter() {
            enters++;
        }

        @Override
        public void onExit() {
            exits++;
        }
    }

    @Test
    void defaultScreenIsNotPinned() {
        assertFalse(new UiScreen("plain", new Group()).isPinned());
    }

    @Test
    void pinnedPopRetainsRootInPinnedLayer() {
        Group container = new Group();
        Group base = new Group();
        UiStack stack = new UiStack(container, base);
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);
        // Depth after one push: 0 + 1 = 1. onEnter fired once per push: 1.
        assertEquals(1, stack.depth());
        assertEquals(1, map.enters);
        assertEquals(0, map.exits);
        assertEquals(container, map.root().getParent());

        assertEquals("map", stack.pop());
        // Depth after the poll: 1 - 1 = 0, so no modal is open.
        assertEquals(0, stack.depth());
        assertFalse(stack.modalOpen());
        assertEquals("-", stack.currentName());
        // Retained, not detached: parent is the pinned layer, which is
        // neither the container nor the base, and the root stays visible.
        assertNotNull(map.root().getParent());
        assertNotSame(container, map.root().getParent());
        assertNotSame(base, map.root().getParent());
        assertTrue(map.root().isVisible());
        // Retention skips onExit: still 0 exits, still 1 enter.
        assertEquals(0, map.exits);
        assertEquals(1, map.enters);
        assertTrue(stack.isRetained("map"));
        assertFalse(stack.isRetained("nope"));
        // Container children: base (1) + pinnedLayer (1) + topLayer (1) = 3;
        // the retained root moved out of the container into pinnedLayer.
        assertEquals(3, container.getChildren().size);
    }

    @Test
    void pinnedPopAboveUnpinnedKeepsBelowModal() {
        Group container = new Group();
        UiStack stack = new UiStack(container, new Group());
        CountingScreen below = new CountingScreen("below", false);
        CountingScreen top = new CountingScreen("map", true);
        stack.push(below);
        stack.push(top);
        // Depth after two pushes: 0 + 1 + 1 = 2.
        assertEquals(2, stack.depth());

        assertEquals("map", stack.pop());
        // Depth after polling the pinned top: 2 - 1 = 1 (the screen below).
        assertEquals(1, stack.depth());
        assertTrue(stack.modalOpen());
        assertEquals("below", stack.currentName());
        assertEquals(container, below.root().getParent());
        assertNotNull(top.root().getParent());
        assertNotSame(container, top.root().getParent());
        assertEquals(0, top.exits);
        assertEquals(0, below.exits);
        assertTrue(stack.isRetained("map"));
        assertFalse(stack.isRetained("below"));
    }

    @Test
    void pinnedHandleEscapeRetains() {
        UiStack stack = new UiStack(new Group(), new Group());
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);

        // handleEscape() is pop() != null (ui/UiStack.java:170-172 today),
        // so Esc takes the same retention branch as a programmatic pop.
        assertTrue(stack.handleEscape());
        assertFalse(stack.modalOpen());
        assertEquals(0, map.exits);
        assertTrue(stack.isRetained("map"));
        assertNotNull(map.root().getParent());
    }

    @Test
    void unpinnedPopDetachesExactlyAsBefore() {
        UiStack stack = new UiStack(new Group(), new Group());
        CountingScreen screen = new CountingScreen("plain", false);
        stack.push(screen);

        assertEquals("plain", stack.pop());
        assertNull(screen.root().getParent());
        assertEquals(1, screen.exits);
        assertFalse(stack.modalOpen());
        assertFalse(stack.isRetained("plain"));
    }

    @Test
    void forcePopOnPinnedScreenDetaches() {
        UiStack stack = new UiStack(new Group(), new Group());
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);

        assertEquals("map", stack.forcePop());
        assertNull(map.root().getParent());
        assertEquals(1, map.exits);
        assertFalse(stack.modalOpen());
        assertFalse(stack.isRetained("map"));
    }

    @Test
    void canExitVetoBlocksPinnedPopThenForcePopDetaches() {
        Group container = new Group();
        UiStack stack = new UiStack(container, new Group());
        CountingScreen map = new CountingScreen("map", true);
        map.exitAllowed = false;
        stack.push(map);

        // Vetoed pop is a no-op: name null, depth still 1, root still in
        // the container, no onExit, nothing retained.
        assertNull(stack.pop());
        assertEquals(1, stack.depth());
        assertTrue(stack.modalOpen());
        assertEquals("map", stack.currentName());
        assertEquals(container, map.root().getParent());
        assertEquals(0, map.exits);
        assertFalse(stack.isRetained("map"));

        // forcePop bypasses both the veto and retention: 0 + 1 = 1 exit.
        assertEquals("map", stack.forcePop());
        assertNull(map.root().getParent());
        assertEquals(1, map.exits);
        assertFalse(stack.modalOpen());
        assertFalse(stack.isRetained("map"));
    }

    @Test
    void rePushRetainedScreenReparentsToContainer() {
        Group container = new Group();
        UiStack stack = new UiStack(container, new Group());
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);
        assertEquals("map", stack.pop());
        assertTrue(stack.isRetained("map"));

        stack.push(map);
        // Re-push moves the single root back to the container (no duplicate
        // parent), clears retention, and fires onEnter once per push:
        // 1 (first push) + 1 (re-push) = 2 enters, still 0 exits.
        assertEquals(container, map.root().getParent());
        assertTrue(map.root().isVisible());
        assertEquals(2, map.enters);
        assertEquals(0, map.exits);
        assertFalse(stack.isRetained("map"));
        assertEquals(1, stack.depth());
        assertEquals("map", stack.currentName());

        // Popping the re-pushed pinned screen retains it again.
        assertEquals("map", stack.pop());
        assertEquals(0, map.exits);
        assertTrue(stack.isRetained("map"));
        assertNotSame(container, map.root().getParent());
    }

    @Test
    void removePinnedDetachesRetainedScreen() {
        UiStack stack = new UiStack(new Group(), new Group());
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);
        assertEquals("map", stack.pop());
        assertTrue(stack.isRetained("map"));

        stack.removePinned("map");
        assertNull(map.root().getParent());
        // removePinned detaches with onExit: 0 + 1 = 1 exit.
        assertEquals(1, map.exits);
        assertFalse(stack.isRetained("map"));

        // Removing again is a no-op: exit count stays 1.
        stack.removePinned("map");
        assertEquals(1, map.exits);
        assertNull(map.root().getParent());
    }

    @Test
    void removePinnedUnknownAndNullNamesAreNoOps() {
        UiStack stack = new UiStack(new Group(), new Group());
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);
        assertEquals("map", stack.pop());
        assertTrue(stack.isRetained("map"));

        stack.removePinned("nope");
        stack.removePinned(null);
        // The retained screen is untouched by unknown/null removals.
        assertTrue(stack.isRetained("map"));
        assertEquals(0, map.exits);
        assertNotNull(map.root().getParent());
        assertFalse(stack.modalOpen());
        assertEquals(0, stack.depth());
    }

    @Test
    void nullScreenAndNullRootPushesAreNoOps() {
        UiStack stack = new UiStack(new Group(), new Group());
        stack.push(null);
        stack.push(new UiScreen("noroot", null));
        assertEquals(0, stack.depth());
        assertFalse(stack.modalOpen());
        assertEquals("-", stack.currentName());
        assertNull(stack.pop());
    }

    // --- Slice 1 (batch-next19) retained inertness, appended. ---
    // Parent-owned wiring mirrored here (see class header): retain()
    // disables touchability on the retained root, push() re-enables
    // it, detach() is untouched. Parentage/onEnter/onExit counters
    // for these same sequences are already pinned by the next17
    // rows above and are cited, not duplicated, where they overlap.

    @Test
    void pinnedPopMakesRetainedRootNonInteractive() {
        Group container = new Group();
        Group base = new Group();
        UiStack stack = new UiStack(container, base);
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);
        // Depth after one push: 0 + 1 = 1. A fresh Group root starts
        // touchable-enabled, and push does not change that.
        assertEquals(1, stack.depth());
        assertEquals(Touchable.enabled, map.root().getTouchable());

        assertEquals("map", stack.pop());
        // Depth after the poll: 1 - 1 = 0. Retention keeps the root
        // parented in the pinned layer (not container, not base),
        // visible, with onExit skipped: enters 1, exits 0.
        assertEquals(0, stack.depth());
        assertFalse(stack.modalOpen());
        assertTrue(stack.isRetained("map"));
        assertNotNull(map.root().getParent());
        assertNotSame(container, map.root().getParent());
        assertNotSame(base, map.root().getParent());
        assertTrue(map.root().isVisible());
        assertEquals(1, map.enters);
        assertEquals(0, map.exits);
        // The Slice 1 pin: the retained root is non-interactive.
        assertEquals(Touchable.disabled, map.root().getTouchable());
    }

    @Test
    void rePushRetainedScreenRestoresInteractivity() {
        Group container = new Group();
        UiStack stack = new UiStack(container, new Group());
        CountingScreen map = new CountingScreen("map", true);
        stack.push(map);
        assertEquals("map", stack.pop());
        // After the pinned pop: retained and disabled (previous row);
        // depth 1 - 1 = 0, enters 1, exits 0.
        assertTrue(stack.isRetained("map"));
        assertEquals(Touchable.disabled, map.root().getTouchable());

        // Re-push reparenting/counters are pinned by
        // rePushRetainedScreenReparentsToContainer above (cited, not
        // duplicated); this row pins only the touchability restore:
        // enters 1 + 1 = 2, exits still 0, depth 0 + 1 = 1.
        stack.push(map);
        assertEquals(Touchable.enabled, map.root().getTouchable());
        assertEquals(container, map.root().getParent());
        assertFalse(stack.isRetained("map"));
        assertEquals(2, map.enters);
        assertEquals(0, map.exits);
        assertEquals(1, stack.depth());
    }

    @Test
    void unpinnedPopLeavesTouchableEnabled() {
        UiStack stack = new UiStack(new Group(), new Group());
        CountingScreen screen = new CountingScreen("plain", false);
        stack.push(screen);
        // Depth after one push: 0 + 1 = 1; fresh root is enabled.
        assertEquals(1, stack.depth());
        assertEquals(Touchable.enabled, screen.root().getTouchable());

        assertEquals("plain", stack.pop());
        // Unpinned pop takes detach() (ui/UiStack.java:126-136,
        // untouched by Slice 1): root removed, onExit fired once
        // (0 + 1 = 1), depth 1 - 1 = 0, nothing retained, and the
        // touchable flag is left exactly as it was: still enabled.
        assertNull(screen.root().getParent());
        assertEquals(1, screen.exits);
        assertEquals(0, stack.depth());
        assertFalse(stack.isRetained("plain"));
        assertEquals(Touchable.enabled, screen.root().getTouchable());
    }

    @BeforeAll
    static void headlessFiles() {
        // libGDX 1.14 Cell defaults() recurses while Gdx.files is null;
        // Button construction reaches Cell. Give the fork a Files first.
        if (Gdx.files == null) {
            Gdx.files = new HeadlessFiles();
        }
    }

    @Test
    void keyboardNavigationTabsToNextButtonAndAccepts() {
        UiStack stack = new UiStack(new Group(), new Group());
        Group root = new Group();
        Button first = new Button(new Button.ButtonStyle());
        first.setBounds(0f, 100f, 80f, 24f);
        Button second = new Button(new Button.ButtonStyle());
        second.setBounds(0f, 60f, 80f, 24f);
        boolean[] fired = {false};
        second.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                fired[0] = true;
            }
        });
        root.addActor(first);
        root.addActor(second);
        stack.push(new UiScreen("kbd", root));
        // Push focuses the first widget; Tab cycles to the second and
        // Enter fires its ChangeEvent (keyboardnavigation.cpp:286-299).
        assertTrue(stack.handleNavigationKey(Input.Keys.TAB, false));
        assertTrue(stack.handleNavigationKey(Input.Keys.ENTER, false));
        assertTrue(fired[0]);
        assertEquals("kbd", stack.pop());
        assertFalse(stack.handleNavigationKey(Input.Keys.TAB, false));
    }
}
