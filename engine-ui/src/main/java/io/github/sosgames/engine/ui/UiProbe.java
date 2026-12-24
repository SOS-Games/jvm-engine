package io.github.sosgames.engine.ui;

/**
 * Live UI stack handle for the ui.* console commands. The
 * game binds its stack (and rect store) once at startup.
 * Unbound until then: commands report bound=false, so the
 * headless CLI works with no window.
 */
public final class UiProbe {

    private static volatile UiStack stack;
    private static volatile RectStore rectStore;

    private UiProbe() {
    }

    public static void bind(UiStack stack) {
        UiProbe.stack = stack;
    }

    public static UiStack stack() {
        return stack;
    }

    public static void bindRectStore(RectStore rectStore) {
        UiProbe.rectStore = rectStore;
    }

    public static RectStore rectStore() {
        return rectStore;
    }
}
