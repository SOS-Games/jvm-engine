# engine-3d

Package `io.github.sosgames.engine.threed`. Depends on `engine-gl`, `engine-core`, and `engine-console`. Not 2D-safe.

## Types

- `RenderSubmitter` — one method, `submit(mesh, material, shader, sortKey, depth)`. A scene-graph walker or an ECS system can implement a filler that writes here. This module does not depend on `engine-ecs`.
- `FlatRenderList` — SoA arrays (`mesh`, `material`, `shader`, `sortKey`, `depth`). `ensureCapacity` grows them. `submit` does not allocate once the capacity is enough. `clear` keeps the arrays.
- `PassFilter` / `PassFilters` — accept or reject one item. `sortKey`, `shader`, `and`, `all`.
- `RenderOrdering` / `Orderings` — `SORT_KEY` (key, then front-to-back depth, then submit index), `FRONT_TO_BACK`, `BACK_TO_FRONT`.
- `RenderPass` — name, target name, shader name, material id (`-1` if unset), filter, ordering, and copied 16-float view and projection matrices.
- `RenderPipeline` — ordered list of passes. `select` writes matching item indices, sorted, into a caller buffer that must be at least `list.size()` long. `execute` runs passes in order into caller `items` and `passIds` buffers and reuses an internal scratch array grown to the list size.
- `RenderProbe` — pipeline the console reads. Not the pipeline singleton; games bind the one they run.
- `ReversedZProjection` — column-major perspective matrices. `perspective` replicates libGDX `setToProjection` float for float; `applyReversedZ` rewrites only the depth row (elements 10 and 14): clip-control form `n / (f - n)` and `f * n / (f - n)` with the near/far clamps, or the negated standard row for fallback clip volumes.
- `Frustum` — clip planes from a view-projection matrix, normalized, with positive-vertex AABB and sphere tests. Decisions match the libGDX frustum on captured cases. There is deliberately no scene walk here: traversal stays with the game, whose chunking, horizon, and profiler rules are fused into its walk. Games fill the flat list from their own graph and cull with `Frustum`.
- `Light` / `LightSelector` — plain light struct (position, color, radius, constant/linear/quadratic) and the allocation-free nearest-k picker. A light reaches a mesh when its distance to the mesh AABB is at most twice its radius (origin point when there are no bounds); the worst slot is replaced only by a strictly nearer candidate, so ties keep the earlier light. `select` reports whether the pick changed since the last call so callers can skip uniform uploads (`resetPick` forces one at pass seams); `fillArrays` writes picked pos/diffuse/attenuation (constant, linear, quadratic, radius) into caller buffers in slot order. Per-frame counters feed `lights.stats`.
- `DirectionalShadowMap` — one optional cascade. The depth-texture target is created lazily through the caller's `RenderTargetBackend` (`RenderTargetDesc`, size configurable); a creation failure latches `broken` and disables the feature. `compute` builds the ortho light camera from a direction, center, and half-size (eye distance/near/far are constructor config), with the near-vertical right-vector fallback, texel snapping in light space, and the [0,1] bias matrix folded in — matrices pinned against values captured from the game that donated the math. `intersectsBox` is the light-space caster box test. `beginPass`/`endPass` run the depth-pass state sequence (bind, clip -1..1, less-than/clear 1/color writes off, restore, caller's clip) through `PassState`, so GL stays with the game.
- `ShadowGlsl` — fragment snippet (normal-offset bias, 3x3 PCF, lit outside [0,1]) games splice into their shader. Byte-identical output is pinned by test.
- `LightProbe` / `ShadowProbe` — selector plus cell light count, and shadow feature plus last-pass counts, for the stats commands.

## Commands

`render.passes` → `{bound, count, passes: [{order, name, target, shader, material, items}]}`. Order is pipeline order. `items` is the count the last `select` for that pass chose (zero until then), so a bound pipeline in a running game reports each pass's draw count for the last frame. A pass that draws outside `select` (a manual pass, such as a shadow or sky pass) records its draw count with `recordDraws(passIndex, draws)`; `items` reports that recorded count until the pass first selects, after which the selection count wins even when it is zero. Matrices stay on the pass object and are not inlined into JSON.

`render.steps` → `{bound, dumped, steps: [{name, target, kind}]}`. Steps are whatever the game registered in the bound `StepRegistry` (via `RenderProbe.bindSteps`); engine-3d holds no game step names. Unbound reports `bound: false`, `dumped: false`, and an empty list. Forms: no argument or `list` for the listing; `dump on` queues a full dump for the next reports (`{queued, dumped}`), `dump off` cancels a pending dump (`{queued: false}`); `step <name>` queues one step (`{queued, name}`) and fails with `unknown step: <name>` when the name is not registered. Latch rule: the game names one registered step as the latch step. Reports fire only while armed (queued dump, queued single step, or a game-supplied external flag), and only until the latch step fires; after that reports stop until `resetLatch`. The firing frame redraws passes for its captures, so that frame's counters inflate. A renderer captures on a true `report` return, or registers a `StepRegistry.Listener` and captures there. `render.passes` above is unchanged: counts only.

`lights.stats` → `{bound, lights, avgPicked, maxPicked, uploadsSkipped}`. `lights` is the cell light count the game records on `LightProbe`; the rest are the selector's counters since its last reset (games reset once per frame). Unbound is `bound: false` with zeroes.

`shadows.stats` → `{bound, enabled, size, box, casters, tris}`. `enabled`, `casters`, and `tris` are the last frame the game recorded on `ShadowProbe`; `size` and `box` (half-size) come from the bound cascade. Unbound is `bound: false` with zeroes.

## Hot path

Fill the list, then `execute`, with buffers retained on the renderer. Do not allocate a pass list or a JSON dump per frame. `toJson` is for the console only.

`LightSelector.select` and `fillArrays` allocate nothing after construction, and `DirectionalShadowMap.compute` and `intersectsBox` write into reused arrays. Keep the light structs and shadow pass off per-mesh allocation paths in the game, as with the render list.

Sorting is an insertion sort up to 32 items, then quicksort over the same index buffer, so a thousand-item pass stays off the quadratic path. Item storage stays in submit order so other passes can filter the same frame. Every built-in ordering tiebreaks on submit index, so the result is fully determined either way.
