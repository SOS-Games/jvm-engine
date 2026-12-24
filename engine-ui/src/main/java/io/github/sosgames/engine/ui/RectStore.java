package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.core.WindowRect;

/**
 * Where tracked-window fraction rects persist, keyed by screen
 * name. The game supplies an implementation over its own
 * settings store. Implementations may ignore the name when
 * they are bound to one window at construction. {@code load}
 * returns null when nothing was saved for the name yet.
 */
public interface RectStore {

    WindowRect load(String screenName);

    void save(String screenName, WindowRect rect);
}
