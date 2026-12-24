# engine-core

Package `io.github.sosgames.engine.core`. No dependency on other engine modules. 2D-safe.

## Types

- `EngineInfo` reads `build.properties` (Gradle fills `name` and `version`) and reports `com.badlogic.gdx.Version`.
- `FixedStepLoop` accumulates frame time and runs a fixed tick. `advance` returns the interpolation alpha in `[0, 1)`. Extra time past `maxSteps` is dropped so a stall cannot spiral. The accumulator is a double; the tick still receives the float step.
- `SectionProfiler` is a debug nest of named sections. `begin` / `end` record nanos and call counts in parallel arrays. `record(name, nanos)` adds a span that was already measured, including a time from another thread. `record(section, nanos)` adds to an id this profiler already issued and does not allocate. The first sight of a name may grow the table. A repeat does not. `SectionProfiler.shared()` is the instance `profile.sections` prints. Not for per-draw use.
- `DebugVars` is a name → read/write registry. `DebugVars.shared()` is the process-wide set the console prints. `set` on a read-only var throws.
- `WindowRect` is a plain fraction rect (`x`, `y`, `w`, `h`, y from the top). Games convert their own settings rects to this DTO at the boundary. engine-ui `UiScale.fractionRect` takes it directly.
- `FrameTimingCore` is a rolling 60-frame timing window. Section names and the frame-total index are injected once by the game. `beginFrame`/`begin`/`end`/`endFrame` plus `recordSectionNs` for already-measured spans. No allocation after construction. `resetWindow` seeds 60 fps.
- `FrameProbe` holds the bound `FrameTimingCore` for the `debug.frame` console command. Unbound until a game binds its core.

## Commands

None. This module must not depend on `engine-console`. `engine.info` and `debug.vars` live in the console and call back into these types.

## Hot path

`FixedStepLoop.advance` allocates nothing. `SectionProfiler.record` allocates nothing when the name is already known. Do not grow the profiler or the debug registry inside a tick.
