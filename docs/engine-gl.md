# engine-gl

Package `io.github.sosgames.engine.gl`. Depends on `engine-core` and `engine-console`. Not 2D-safe. No dependency on `engine-3d`.

Nothing here creates a GL context. Types are data and CPU-side logic a backend can drive.

## Types

- `RenderTargetDesc` — immutable size, format name, depth flag, sample count. `rgba` starts from `rgba8`, depth on, one sample.
- `ShaderVariants` — uber-shader preprocessor. Enabled flags are injected as `#define FLAG 1` after an optional `#version` line. Disabled `#ifdef` / `#ifndef` / `#if` / `#else` / `#endif` blocks are stripped so the variant that reaches the driver is lean. `#if` accepts an identifier, `!identifier`, or `defined(identifier)`. Other expressions throw. Managed flags must be C-style identifiers and must not also be `#define`d in the source.
- `GlStateCache` — remembers program, blend, depth test, cull, and texture unit bindings. A repeated bind returns false and does not count as issued. `reset` forgets the cache. The backend still issues the real GL call when the method returns true.
- `GpuTimerRing` — fixed ring of timer slots. `tryBegin` returns `-1` when every slot is still occupied. It does not wait. `complete` stores a result. `poll` copies the oldest ready prefix and frees those slots. A newer slot that finishes first stays queued until the older one completes, so results stay in begin order. `frame` stamps the next begin. `discard` removes one slot that is still on the GPU. `expire(maxAgeFrames)` does that for every awaiting slot whose begin frame is at least that many frames behind. A drop increments `dropped` and is not stored as `0` ns, so it cannot hide a later sample.
- `GpuQueryBackend` / `GpuTimer` — the backend begins and ends a query for a slot and later reports `available` plus nanos. Several intervals may be open at once. `tryBegin` returns the slot index (`-1` when the ring is full). `end(slot)` closes that slot. `resolve(slot)` stores one ended query when it is ready and returns the nanos, or `-1` when it is not. `poll` asks the backend and completes ready slots that have been ended. It never blocks on `available == false`, and it does not read an interval that is still open. `discard` and `expire` match the ring.
- `GlProbe` — ring the `gl.timers` command reads.

## Commands

`gl.timers` → `{bound, capacity, occupied, ready, dropped, samples[]}`. Samples are the ready prefix and are not consumed. `dropped` counts slots removed by `discard` or `expire`, not samples. Unbound is `bound: false` and `dropped: 0`.

## Hot path

`GlStateCache` bind methods and `GpuTimerRing.tryBegin` / `poll` / `discard` / `expire` allocate nothing when the ring was constructed up front. `GpuTimer.tryBegin` / `end` / `poll` / `resolve` do not allocate either. Do not build shader source on the draw path; preprocess variants at load.
