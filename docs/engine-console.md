# engine-console

Package `io.github.sosgames.engine.console`. Depends on `engine-core` only. 2D-safe.

## Types

- `Command` / `CommandRegistry` — register by name, tokenize a line, run it. Unknown commands, bad quotes, and thrown exceptions become a failed result. They do not escape the registry.
- `CommandResult` — `ok` plus a `Json` payload, or `error` text. `json(command)` writes the envelope `{"ok","command","data"|"error"}`.
- `Json` — small writer and parser. No third-party JSON library. Objects preserve insertion order. Non-finite numbers are rejected.
- `ConsoleModule` — `ServiceLoader` hook. `id`, `order`, `register`. Lower `order` loads first.
- `HeadlessCli` — `boot()` loads every `ConsoleModule` on the classpath, runs one command line, prints one JSON object, returns `0` or `1`. `main` exits with that code.

## Commands

| Name | Data |
| --- | --- |
| `help` | `commands[]` of `{name, description}` sorted by name |
| `engine.info` | `name`, `version`, `gdx` |
| `debug.vars` | `vars[]` from `DebugVars.shared()` |
| `profile.sections` | `depth`, `sections[]` of `{name, nanos, calls}` from `SectionProfiler.shared()` |
| `debug.frame` | Rolling 60-frame window from the bound `FrameTimingCore`: `fps`, `frameMs`, `frameMaxMs`, `frameP95Ms`, `medianMs`, `worstFrameMs`, `worstSection`, `hitchCount33`, `cpu[]` of last-frame `{name, ms, calls}`. Unbound reports zeros. Distinct source from `profile.sections`: cumulative totals there, last-frame times here |

Other modules add commands by shipping `META-INF/services/io.github.sosgames.engine.console.ConsoleModule`. Do not make `engine-console` compile against those modules.

## CLI

```bash
./gradlew :engine-console:run --args="help"
```

The `run` task appends `engine-ecs`, `engine-lua`, `engine-mod`, `engine-gl`, `engine-3d`, and `engine-physics` to the runtime classpath only.

## Hot path

The console is a debug tool. Allocating the JSON buffer is fine. Do not call it from a render loop.
