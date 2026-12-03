# engine-ecs

Package `io.github.sosgames.engine.ecs`. 2D-safe. Depends on `engine-core`, `engine-console`, and [ashley](https://github.com/SOS-Games/ashley). No dependency on `engine-gl`, `engine-3d`, or `engine-physics`.

`SOS-Games/ashley` is the Apache-2.0 fork of libgdx/ashley (branch `sos`). It is Ashley 1.7.4 by Stefan Bachmann and the contributors listed in that repo's `AUTHORS`, plus the SOS-Games changes in its `CHANGES.md`: generational entity refs, index-ordered iteration, and multiple systems per class. The jar ships Ashley's `LICENSE` and `NOTICE` under `META-INF/`. Apache-2.0 can be linked from this GPLv3 build. Do not also depend on `com.badlogicgames.ashley:ashley`. That jar has no generational refs and keeps one system per class.

## Dependency

Pinned JitPack coordinate (`sos` commit `2cf3ca91514f1a052d5439ba1d0e7403a94a77dd`):

```
com.github.SOS-Games:ashley:2cf3ca91514f1a052d5439ba1d0e7403a94a77dd
```

`ashleyCommit` in `gradle.properties` is that commit. `engine-ecs` depends on it as `api` and resolves it from `https://jitpack.io`, limited to group `com.github.SOS-Games`. libGDX core `1.14.0` arrives transitively from the fork and from `engine-core`. It does not need an OpenGL context.

`settings.gradle` prefers a sibling checkout of this fork, then the older repo, and otherwise leaves the pin alone:

1. `file("../ashley").isDirectory()` — `includeBuild` `SOS-Games/ashley`.
2. Otherwise `file("../ashley-fork").isDirectory()` — `includeBuild` the older checkout.
3. Otherwise JitPack. CI and the cloud VM take this path.

Either included build substitutes both coordinates with `project(":")`:

- `com.github.SOS-Games:ashley` (any version, including the JitPack pin)
- `io.github.sosgames:ashley` (the fork's own publication, `1.7.4-sos.1`)

The included build is the repo root (`rootProject.name = 'ashley'`). Gradle compiles that root project's `src/main/java`, which is the API this module calls.

## Games

Use Ashley. This module does not wrap `Entity`, `Component`, `EntitySystem`, `Family`, or `ComponentMapper`.

```java
PooledEngine engine = new PooledEngine();
ComponentMapper<Health> health = ComponentMapper.getFor(Health.class);

Entity entity = engine.createEntity();
entity.add(new Health());
engine.addEntity(entity);
long ref = entity.ref();

engine.addSystem(new HealthSystem());
engine.update(deltaSeconds);

Entity again = engine.resolve(ref); // null once that entity is gone, even if the object or slot was reused
```

Fork behavior games can rely on:

- `Entity.ref()` / `Engine.resolve(long)` / `EntityRef`. A ref is `(generation << 32) | index`. `EntityRef.NONE` (`0L`) is never valid. Refs are assigned when `addEntity` is called, including when the add is delayed. They are cleared before `EntityListener.entityRemoved` runs.
- `getEntities()` and every family stay ordered by `Entity.getIndex()`. Freed slots are reused oldest first.
- `addSystem` keeps every instance. Systems run by priority (lower first), then insertion order. `getSystem(Class)` returns the first instance added.

`EcsProbe.bind(engine)` selects the engine the console inspects. `bind(null)` clears it. The engine is not a singleton.

A game can keep its scene graph and create entities only for the systems that need them. Nothing in this package draws. `engine-3d` still takes a flat render list filled by the game.

`EcsView.of(engine)` is the read-only counts face: `entityCount`, `componentCount`, `systemCount`, `familyCount`. `familyCount` is how many families that engine has registered (`getEntitiesFor` or an entity listener). Ashley keeps that map package-private, so the view reads `familyManager.families` on the pinned commit. That read is for diagnostics, not for a tick.

## Commands

Each command returns `"ok": true` when nothing is bound. `bound` is false and the counts or lists are empty.

| Command | Data |
| --- | --- |
| `ecs.stats` | `{bound, entities, components, systems, families}` |
| `ecs.systems` | `{bound, systems: [{class, priority, enabled}]}` in update order. `enabled` is `checkProcessing()`. Two instances of one class are both listed. |
| `ecs.entities` | `{bound, entities: [{index, generation, ref, components}]}` in slot-index order. `ref` is `EntityRef.toString` (`#index@generation`). `components` is each component's class name. |

## Hot path

`Engine.update` and family iteration belong to Ashley. Do not allocate inside `EntitySystem.update` on the frame path. The console builds JSON when a command runs. Do not call it from a tick.
