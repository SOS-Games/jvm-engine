package io.github.sosgames.engine.lua;

/**
 * A game API installed into every script environment.
 * {@code name} is an identifier ({@code game}) or a dotted path ({@code game.player}).
 * The same table is also returned from {@code require}.
 */
public interface LuaApiModule {
    String name();

    void install(LuaBindings bindings);
}
