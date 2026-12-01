package io.github.sosgames.engine.lua;

import java.util.List;

/**
 * One loaded script. Its globals are not shared with any other script.
 * A failed {@link LuaHost#reload(String, String)} keeps this environment in place.
 */
public final class LuaScript {
    private final LuaHost host;
    private final String name;
    private Sandbox.ScriptEnv env;
    private List<Object> returns;
    private long instructions;
    private int errors;
    private String status = "ok";
    private String lastError;
    private int lastLine = -1;

    LuaScript(LuaHost host, String name, Sandbox.ScriptEnv env, List<Object> returns) {
        this.host = host;
        this.name = name;
        this.env = env;
        this.returns = returns;
    }

    public String name() {
        return name;
    }

    /** {@code ok} after the last successful run, {@code error} after the last failed call or reload. */
    public String status() {
        return status;
    }

    public long instructions() {
        return instructions;
    }

    public int errors() {
        return errors;
    }

    public String lastError() {
        return lastError;
    }

    public int lastLine() {
        return lastLine;
    }

    /** Values returned by the chunk that loaded or reloaded this script. */
    public List<Object> returns() {
        return returns;
    }

    public boolean has(String function) {
        return env.has(function);
    }

    /** Read one global. Functions cannot cross into Java. */
    public Object get(String global) {
        if (global == null || global.isBlank()) {
            throw new IllegalArgumentException("global");
        }
        return env.get(global);
    }

    /**
     * Call a global function. A missing function is a no-op and returns an empty list.
     * {@code onInit}, {@code onUpdate}, and game events all use this.
     */
    public List<Object> call(String function, Object... args) {
        if (function == null || function.isBlank()) {
            throw new IllegalArgumentException("function");
        }
        if (!env.has(function)) {
            return List.of();
        }
        return host.execute(name, env, this, () -> env.call(function, args));
    }

    /** Compile and run source inside this script's environment. */
    public List<Object> eval(String source) {
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        return host.execute(name, env, this, () -> env.run(source));
    }

    Sandbox.ScriptEnv env() {
        return env;
    }

    void replace(Sandbox.ScriptEnv env, List<Object> returns) {
        this.env = env;
        this.returns = returns;
    }

    void addInstructions(long count) {
        if (count > 0) {
            instructions += count;
        }
    }

    void noteSuccess() {
        status = "ok";
        lastError = null;
        lastLine = -1;
    }

    void noteError(String message, int line) {
        status = "error";
        errors++;
        lastError = message;
        lastLine = line;
    }
}
