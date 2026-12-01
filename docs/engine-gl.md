# engine-gl

Package `io.github.sosgames.engine.gl`. Depends on `engine-core` and `engine-console`. Not 2D-safe. No dependency on `engine-3d`.

Nothing here creates a GL context. Types are data and CPU-side logic a backend can drive.

## Types

- `RenderTargetDesc` — immutable size, format name, depth flag, sample count. `rgba` starts from `rgba8`, depth on, one sample.
- `ShaderVariants` — uber-shader preprocessor. Enabled flags are injected as `#define FLAG 1` after an optional `#version` line. Disabled `#ifdef` / `#ifndef` / `#if` / `#else` / `#endif` blocks are stripped so the variant that reaches the driver is lean. `#if` accepts an identifier, `!identifier`, or `defined(identifier)`. Other expressions throw. Managed flags must be C-style identifiers and must not also be `#define`d in the source.
- `GlStateCache` — remembers program, blend, depth test, cull, and texture unit bindings. A repeated bind returns false and does not count as issued. `reset` forgets the cache. The backend still issues the real GL call when the method returns true.
- `GpuTimerRing` — fixed ring of timer slots. `tryBegin` returns `-1` when every slot is still occupied. It does not wait. `complete` stores a result. `poll` copies the oldest ready prefix and frees those slots. A newer slot that finishes first stays queued until the older one completes, so results stay in begin order.
- `GpuQueryBackend` / `GpuTimer` — the backend begins and ends a query for a slot and later reports `available` plus nanos. `GpuTimer.poll` asks the backend and completes ready slots. It never blocks on `available == false`.
- `GlProbe` — ring the `gl.timers` command reads.

## Commands

`gl.timers` → `{bound, capacity, occupied, ready, samples[]}`. Samples are the ready prefix and are not consumed. Unbound is `bound: false`.

## Hot path

`GlStateCache` bind methods and `GpuTimerRing.tryBegin` / `poll` allocate nothing when the ring was constructed up front. Do not build shader source on the draw path; preprocess variants at load.
