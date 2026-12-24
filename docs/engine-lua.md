# engine-lua

Package `io.github.sosgames.engine.lua`. Depends on `engine-core` and `engine-console`. 2D-safe. No dependency on `engine-gl`, `engine-3d`, or `engine-physics`.

Runtime is [LuaJ](https://github.com/luaj/luaj) `org.luaj:luaj-jse:3.0.1` (MIT, Lua 5.2), as an `implementation` dependency so games do not compile against LuaJ types. The host never loads `JseIoLib`, `JseOsLib`, `JseBaseLib`, `LuajavaLib`, `PackageLib`, `DebugLib`'s public table, or `LuaJC`.

## Types

- `LuaHost` — limits, print sink, resolver, API modules, and the scripts it has loaded. Not a singleton. One host is used from one thread.
- `LuaScript` — one environment. `load` runs the chunk. `call` runs a global (`onInit`, `onUpdate`, or a game event). A missing function is a no-op. `eval` runs more source in that same environment. `returns` is what the chunk returned.
- `LuaApiModule` / `LuaBindings` / `LuaFunction` / `LuaArgs` — the allow-list a game installs. `addModule(name, bindings -> ...)` is the usual shape. Dotted names (`game.player`) create nested tables and answer `require`.
- `ScriptResolver` / `MapScriptResolver` / `ScriptPaths` — `require` source. The path passed to `resolve` is already canonical (`a/b.lua`).
- `LuaOutput` — `print` sink. Default is a `java.util.logging` logger, not stdout.
- `LuaScriptException` — compile or runtime failure. `script()` and `line()` (`-1` when unknown). The message includes the script name.
- `LuaProbe` — host the console reads. `bind(null)` clears it.

`reload(name, source)` builds a fresh environment, installs the APIs again, and runs the new source. If that throws, the previous environment stays and `lastError` is set.

## Sandbox

Each script gets its own globals. A mod cannot read or write another script's globals.

Environments share one template built once per host (and rebuilt when modules or functions are added). Each script gets a small instance table linked to the shared base with an `__index` metatable, so libraries and API modules install once instead of per script. Global writes land in the instance table. The `string`, `table`, `math`, and `bit32` tables and the module root tables (for example `openmw`) are shallow-cloned per script, so patching `string.byte` or setting `openmw.self` stays script-local. Module leaf tables are shared, as in a single-state host, so writing into a leaf table is visible to later scripts.

Compiled chunks are cached by path on the host (`hasCompiled`, `compiledPrototypeCount`). A repeat `load` with a null source, and every repeat `require`, reuse the compiled prototype and skip recompilation; the chunk still executes fresh in each script's own environment, so require state stays isolated per script. Passing source always recompiles and refreshes the cache entry.

Java values convert to Lua tables through a memo keyed by the Java map or list. Repeat conversions of a stored table (for example a storage section value) return a shallow copy of the cached conversion instead of reconverting every entry. Top-level writes to the copy stay script-local; deeper tables stay shared, as they already did for top-level memo hits.

These are not installed: `io`, `debug`, `dofile`, `loadfile`, `luajava`, `coroutine`, `package.loadlib`, `package.searchers`, `package.path`. `os` exposes only `clock` (seconds since that environment was created) and `time` (Unix seconds). There is no `os.execute`, `os.exit`, `os.remove`, `os.rename`, `os.getenv`, or `os.tmpname`.

`load` and `loadstring` compile text only (mode `"t"`). A chunk whose bytes start with the Lua bytecode signature, or a load whose mode has no `t`, returns `nil` plus `binary chunks are disabled`. The undumper is never installed, so a bytecode blob is not executed even if that check is skipped. `string.dump` is removed. `LuaJC` (Lua compiled to Java bytecode) is not installed.

`require` does not search the disk or the classpath. It rejects `..`, a leading `/`, a `:`, and backslashes, then asks the resolver for the canonical path. `package.preload[name]` runs first when it is a function. API modules are already in `package.loaded`. Replacing `package.searchers` does nothing.

`LuaJ` keeps one process-wide string metatable. The host seals it before any script runs, removes `dump` from it, and sets `__metatable` so `getmetatable("")` does not return the table. Method calls such as `("A"):byte()` keep working. Assigning `string.byte` in one script does not change another script.

Each run (load, call, eval, require inside them) stops when it exceeds the host instruction limit. The failure is a `LuaScriptException` whose message contains `instruction budget exceeded`. The counter resets every top-level Java call, so `onUpdate` can run every frame. The thrown error is not a Lua error: `pcall` and `xpcall` cannot catch it and keep looping. A wall-clock timeout (`setTimeoutMillis`, `0` means off) uses the same path and says `execution timed out`.

`coroutine` is absent. LuaJ resumes coroutines on real Java threads, which a mod could use to spawn threads inside one budget.

The instruction limit does not cap a single allocation such as a huge `string.rep`. Do not treat the host as a memory quota.

## API registration

```java
LuaHost host = new LuaHost();
host.setInstructionLimit(LuaHost.DEFAULT_INSTRUCTION_LIMIT);
host.setOutput((script, message) -> logger.info(script + ": " + message));
host.setResolver(new MapScriptResolver().put("lib.lua", "return { n = 1 }"));
host.addModule("game", api -> {
    api.function("health", args -> 10);
    api.table("player", player -> player.string("name", "hero"));
});
host.bind("log", args -> {
    hostLog(args.string(1));
    return null;
});
LuaScript script = host.load("mod.lua", source);
script.call("onInit");
script.call("onUpdate", dt);
script.call("onActivate", id);
```

Indexes on `LuaArgs` start at 1. Return `null`, a boolean, a number, a string, a `List`, or a `Map`. Other Java types are rejected, and Lua functions, threads, and userdata are not converted into Java. There is no reflective Java bridge.

Register modules before `load` (or call `reload` after). `addModule` also installs into scripts that are already loaded.

## Commands

`LuaProbe.bind(host)` selects the host. Unbound stats and script lists stay `"ok": true` with `bound: false`.

| Command | Data |
| --- | --- |
| `lua.stats` | `bound`, `lua`, `runtime`, `scripts`, `instructions`, `errors`, `instructionLimit`, `timeoutMillis` |
| `lua.scripts` | `bound`, `uniqueScripts` (paths with a loaded instance), `attemptedPaths` (all paths seen, including require-only and failed), `instances`, `cacheHits`, `cacheMisses`, `scripts[]` of `{name, path, status, instructions, errors, error}` |
| `lua.startup` | Optional count (default 20, max 200). `bound`, `uniqueScripts`, `attemptedPaths`, `instances`, `cacheHits`, `cacheMisses`, phase totals `readMs`/`compileMs`/`execMs`/`envMs`/`totalMs`, and `slowest[]` of `{path, instances, cacheHits, cacheMisses, readMs, compileMs, execMs, envMs, totalMs, lastError}` |
| `lua.profile` | `bound`, `enabled`, `scripts[]` of `{path, calls, avgMs, maxMs, totalMs, avgInstructions, instructions, errors, lastError}`. Rows exist only while the host profiler is on; otherwise `enabled` is false and the list is empty |
| `lua.errors` | `bound`, `errors[]` of `{script, path, message, line}`, newest first (bounded ring of 64) |
| `lua.eval` | The rest of the line is the snippet. Data is `{ok, result, results, output, error, instructions}` and `line` when `ok` is false. A script error is still a successful command. `missing code` fails the command. |

Load statistics live on `LuaHost.loadStats()` (`ScriptLoadStats`), keyed by
the path passed to `load(name, path, source, extras)`. Instances after the
first for a path count as cache hits. `loadedUniquePaths()` counts paths
with at least one loaded instance; `uniquePaths()` counts every path seen,
including require-only and failed paths. Timing splits source read (reported by the
game via `noteRead`), environment open, chunk compile, and chunk exec.
Compile time is zero on a prototype-cache hit.
Runtime rows are recorded per path only while
`LuaHost.setProfilerEnabled(true)`; with the profiler off, calls take the
same path as before and allocate nothing extra.

`lua.eval` uses a fresh environment. When a host is bound it gets that host's APIs, resolver, and limits, and does not see loaded scripts' globals. Unbound eval uses a throwaway host.

```bash
./gradlew :engine-console:run --args="lua.stats"
./gradlew :engine-console:run --args="lua.eval return 1+1"
```

## Hot path

Loading, `require`, and the console allocate. `LuaScript.call` goes through the LuaJ interpreter, which allocates, so do not call it from a draw loop. The instruction hook increments a counter and updates LuaJ's debug frame so a budget error can include a line number. It allocates when the budget trips.

Dec 2026 Lua batch: Sandbox now captures the registration tables scripts return (engineHandlers, eventHandlers, interface) instead of only globals, falls back to init.lua when a bare module name is requested, and a script may declare extra modules (openmw.self) that are published before it runs. LuaScript.callEvent/hasEvent dispatch those handlers, and LuaHost.installInterface publishes a named interface table into every script environment as openmw.interfaces.<Name> so another script can call it. Nested function tables convert tolerantly to Java (a non-function entry logs and skips rather than dropping the whole table), and LuaObjectTable builds tables whose fields may be plain data or Java functions - the shape used for settings section objects.
