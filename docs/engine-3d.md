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

## Commands

`render.passes` → `{bound, count, passes: [{order, name, target, shader, material, items}]}`. Order is pipeline order. `items` is the count the last `select` for that pass chose (zero until then), so a bound pipeline in a running game reports each pass's draw count for the last frame. A pass that draws outside `select` (a manual pass, such as a shadow or sky pass) records its draw count with `recordDraws(passIndex, draws)`; `items` reports that recorded count until the pass first selects, after which the selection count wins even when it is zero. Matrices stay on the pass object and are not inlined into JSON.

## Hot path

Fill the list, then `execute`, with buffers retained on the renderer. Do not allocate a pass list or a JSON dump per frame. `toJson` is for the console only.

Sorting is an insertion sort up to 32 items, then quicksort over the same index buffer, so a thousand-item pass stays off the quadratic path. Item storage stays in submit order so other passes can filter the same frame. Every built-in ordering tiebreaks on submit index, so the result is fully determined either way.
