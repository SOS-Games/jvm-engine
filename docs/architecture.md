# Architecture

Shared modular engine. Games compose modules. `engine-core` is the only required module; every other module is optional.

Package root: `io.github.sosgames.engine`. Coordinates: `com.github.SOS-Games.jvm-engine:<module>:<version>`.

The realistic renderer stays in `jvm-mw`. It consumes `engine-gl` and `engine-3d`. It is not a module here.

## Dependency rules

- Dependencies point toward `engine-core`. No cycles.
- Every module except `engine-core` depends on `engine-console` and registers commands there.
- 2D-safe modules never depend on `engine-gl`, `engine-3d`, or `engine-physics`.
- `engine-3d` depends on `engine-gl`. `engine-gl` does not depend on `engine-3d`.
- `engine-ecs` depends on `engine-core`, `engine-console`, and [ashley](https://github.com/SOS-Games/ashley) (Apache-2.0). It does not depend on `engine-gl`, `engine-3d`, or `engine-physics`. A game fills the flat render list from a scene graph or from ECS. The list does not care which.
- Hot paths stay allocation-free. See the module docs for which types are frame-safe.

## Starter slice

These subprojects exist.

```
engine-core
engine-console → engine-core
engine-ecs     → engine-core, engine-console, ashley
engine-lua     → engine-core, engine-console
engine-mod     → engine-lua, engine-core, engine-console
engine-procgen → engine-core, engine-console
engine-gl      → engine-core, engine-console
engine-3d      → engine-gl, engine-core, engine-console
engine-physics → engine-core, engine-console, gdx-bullet
engine-ui      → engine-core, engine-console
```

`ashley` is not a module. It is the Apache-2.0 fork [SOS-Games/ashley](https://github.com/SOS-Games/ashley) (`com.github.SOS-Games:ashley`, pinned `sos` commit, JitPack). A sibling `../ashley` checkout replaces that pin; `../ashley-fork` is used only when `../ashley` is absent. See [engine-ecs.md](engine-ecs.md). The jar carries Ashley's `LICENSE` and `NOTICE` (Stefan Bachmann and contributors).

| Module | 2D-safe | Commands | Role |
| --- | --- | --- | --- |
| `engine-core` | yes | none (no console dependency) | Build info, fixed timestep, section profiler, debug vars |
| `engine-console` | yes | `help`, `engine.info`, `debug.vars`, `profile.sections` | Registry, JSON, headless CLI |
| `engine-ecs` | yes | `ecs.stats`, `ecs.systems`, `ecs.entities` | Ashley ECS beside a scene graph |
| `engine-lua` | yes | `lua.stats`, `lua.scripts`, `lua.startup`, `lua.profile`, `lua.errors`, `lua.eval` | Sandboxed Lua 5.2. Games bind their own APIs |
| `engine-mod` | yes | `mod.list`, `mod.resolve`, `mod.conflicts`, `mod.validate` | Layered VFS, mod load order, Lua entry scripts |
| `engine-procgen` | yes | `procgen.styles`, `procgen.dungeon`, `procgen.stats` | Seeded dungeon layouts (corridor, accretion, template-stitch), placements, ASCII maps |
| `engine-gl` | no | `gl.timers` (`dropped` counts expired slots), `gl.textures` | Targets and target factory, shader-variant preprocessor, state cache, GPU timer ring, DDS parser, texture cache |
| `engine-3d` | no | `render.passes` (with last selected counts), `lights.stats`, `shadows.stats` | Flat render list, pass filter/sort, ordered passes, reversed-Z projection, frustum, light picking, directional shadow cascade |
| `engine-physics` | no | `physics.stats`, `physics.bodies`, `physics.raycast` | Bullet dynamics world, per-actor capsules, kinematic platforms, and a kinematic character solver. Not 2D-safe |
| `engine-ui` | yes | `ui.screens`, `ui.layout` | 2D widget tree: pure models, Scene2D widgets, window framework over a rect store |

`cygnus-engine` may depend on `engine-core`, `engine-console`, `engine-ecs`, `engine-lua`, `engine-mod`, and the future 2D-safe modules. It must not take `engine-gl`, `engine-3d`, `engine-physics`, or `engine-toon`.

## Planned modules

Not subprojects yet. Boundaries if you add one:

| Module | May depend on | Must not depend on | Boundary |
| --- | --- | --- | --- |
| `engine-ai` | `engine-core`, `engine-console`, `engine-ecs` | `engine-gl`, `engine-3d`, `engine-physics` | 2D/3D-agnostic decisions. Reads ECS or plain data. Does not know about meshes or cameras. |
| `engine-toon` | `engine-3d` (and its transitive modules) | `engine-physics`, `engine-ui` | Toon shading on the 3D pass pipeline. Shader variants go through `engine-gl`. Not the realistic renderer. |
| `engine-editor` | `engine-ui`, `engine-console`, `engine-core` | `engine-gl`, `engine-3d`, `engine-physics` | Editor shell. A 3D viewport stays in the game that already wires `engine-3d`. |

```
                    engine-editor
                         |
                      engine-ui
                         |
engine-ai → engine-ecs   |
       \      |          |
        engine-console → engine-core
               |            ↑
           engine-lua       |
               |            |
           engine-mod    engine-procgen
                            ↑
                       engine-physics   (no renderer edge)

engine-toon → engine-3d → engine-gl → engine-core
                  |            |
                  └─ engine-console
```

`engine-lua`, `engine-mod`, `engine-physics`, and `engine-procgen` in the diagram are already subprojects. The other names there are still planned. See [engine-mod.md](engine-mod.md) for VFS layering and [engine-physics.md](engine-physics.md) for capsules, rigid bodies, and kinematic platforms. `jvm-mw` still cooks land and NIF shapes itself.

`jvm-mw` links the realistic renderer beside `engine-3d`. `jvm-dungeon-crawler` and the toon tank game do the same, with the tank game taking `engine-toon` once that module exists.
