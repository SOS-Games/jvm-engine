package io.github.sosgames.engine.lua;

import java.util.logging.Logger;

/** Where sandboxed {@code print} goes. Not {@code System.out}. */
public interface LuaOutput {
    void print(String script, String message);

    static LuaOutput logger() {
        Logger log = Logger.getLogger("io.github.sosgames.engine.lua");
        return (script, message) -> log.info(() -> script + ": " + message);
    }

    static LuaOutput discard() {
        return (script, message) -> {
        };
    }
}
