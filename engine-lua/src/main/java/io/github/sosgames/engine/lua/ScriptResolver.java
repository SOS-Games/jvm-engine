package io.github.sosgames.engine.lua;

/**
 * Reads script source for {@code require}. {@code path} is already canonical
 * ({@code a/b.lua}, forward slashes, no {@code ..}). Return null when the module is absent.
 * Do not open paths other than the one passed in.
 */
public interface ScriptResolver {
    String resolve(String path);

    static ScriptResolver empty() {
        return path -> null;
    }
}
