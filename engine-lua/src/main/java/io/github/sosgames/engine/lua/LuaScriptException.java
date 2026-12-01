package io.github.sosgames.engine.lua;

/** A script failed to compile or run. {@link #line()} is -1 when the runtime did not report one. */
public final class LuaScriptException extends RuntimeException {
    private final String script;
    private final int line;

    LuaScriptException(String script, int line, String message, Throwable cause) {
        super(message == null || message.isEmpty() ? "lua error" : message, cause);
        this.script = script == null ? "" : script;
        this.line = line;
    }

    public String script() {
        return script;
    }

    public int line() {
        return line;
    }

    static int lineOf(String script, String message) {
        if (message == null || script == null || script.isEmpty()) {
            return -1;
        }
        int from = 0;
        while (from < message.length()) {
            int at = message.indexOf(script, from);
            if (at < 0) {
                return -1;
            }
            int line = digitsAfter(message, at + script.length());
            if (line > 0) {
                return line;
            }
            from = at + script.length();
        }
        return -1;
    }

    private static int digitsAfter(String message, int i) {
        if (i >= message.length() || message.charAt(i) != ':') {
            return -1;
        }
        int j = i + 1;
        int line = 0;
        boolean any = false;
        while (j < message.length()) {
            char c = message.charAt(j);
            if (c < '0' || c > '9') {
                break;
            }
            any = true;
            line = line * 10 + (c - '0');
            j++;
        }
        return any ? line : -1;
    }
}
