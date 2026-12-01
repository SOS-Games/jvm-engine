package io.github.sosgames.engine.console;

/** Success carries {@code data}. Failure carries {@code error}. Both become one JSON object. */
public final class CommandResult {
    private final boolean ok;
    private final String error;
    private final Json.Value data;

    private CommandResult(boolean ok, String error, Json.Value data) {
        this.ok = ok;
        this.error = error;
        this.data = data;
    }

    public static CommandResult ok(Json.Value data) {
        return new CommandResult(true, null, data == null ? Json.nul() : data);
    }

    public static CommandResult fail(String error) {
        return new CommandResult(false, error == null ? "" : error, null);
    }

    public boolean ok() {
        return ok;
    }

    public String error() {
        return error;
    }

    public Json.Value data() {
        return data;
    }

    public String json(String command) {
        Json.Obj obj = Json.obj().put("ok", ok).put("command", command == null ? "" : command);
        if (ok) {
            obj.put("data", data);
        } else {
            obj.put("error", error);
        }
        return obj.toString();
    }
}
