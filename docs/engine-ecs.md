# engine-ecs

Package `io.github.sosgames.engine.ecs`. Depends on `engine-core` and `engine-console`. 2D-safe. No dependency on `engine-gl`, `engine-3d`, or (later) `engine-physics`.

## Types

- `Component` — marker for plain data on an entity.
- `EcsWorld` — creates and destroys entities, stores components, runs `EcsSystem`s in registration order.
- `EcsView` — `entityCount`, `componentCount`, `systemCount`. The stats command and a future Ashley adapter both speak this. `EcsWorld` implements it. Do not depend on Ashley until a fork coordinate is pinned; implement `EcsView` on the wrapper when that happens.
- `Family` — match entities that have all of the given component types. `EcsWorld.forEach` walks alive matches.
- `EcsProbe` — process-wide world the console reads. `bind(null)` clears it. Games bind the world they want inspected. The world is not a singleton.

Entity ids pack a slot and a generation. A stale id throws. Destroyed slots are reused.

This world is optional. `jvm-mw` can keep its scene graph and create entities only for the systems that need them. Rendering does not go through this package.

## Commands

`ecs.stats` → `{bound, entities, components, systems}`. Unbound is `bound: false` and zeros, still `"ok": true`.

## Hot path

`update` and `forEach` walk dense slot arrays. Per-entity component maps are for sparse gameplay data, not for the renderer. Do not allocate inside `EcsSystem.update` on the frame path; the starter storage itself may allocate when a component map grows.
