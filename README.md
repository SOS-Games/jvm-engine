# jvm-engine

Shared GPLv3 modular Java engine for SOS-Games. Java 21, Gradle 9.3.1, libGDX 1.14.0.

`engine-core` is the only required module. Games add only the optional modules they use. `jvm-mw`, `jvm-dungeon-crawler`, and the toon tank game take the 3D modules they need. `cygnus-engine` can depend on the 2D-safe modules and skip GL, 3D, and physics. The realistic renderer stays in `jvm-mw`; this engine supplies reusable rendering, physics, UI, console, ECS, Lua, and mod-loading pieces.

## Modules

| Module | Depends on | 2D-safe | Role |
| --- | --- | --- | --- |
| `engine-core` | — | yes | Version, fixed timestep, profiler, debug vars, frame timing/probe, window rects |
| `engine-console` | core | yes | Command registry, JSON results, headless CLI |
| `engine-ecs` | core, console, [ashley](https://github.com/SOS-Games/ashley) | yes | Ashley ECS beside an existing scene graph |
| `engine-lua` | core, console | yes | Sandboxed Lua 5.2 scripts |
| `engine-mod` | lua, core, console | yes | Layered VFS, mod load order, Lua entry scripts |
| `engine-procgen` | core, console | yes | Seeded 2D dungeon layouts (corridor and accretion) with headless console commands |
| `engine-ui` | core, console, libGDX | yes | 2D widget tree and UI models: window chrome, dialogs, stat rows, console and debug-toggle shells, screen stack/fader; no GL, 3D, physics, ECS, or Lua dependency |
| `engine-gl` | core, console | no | Render-target descriptions and factory, shader variants, GL state cache, texture cache, DDS parser and CPU DDS decoder, GPU timer ring with timestamp-query host |
| `engine-3d` | gl, core, console | no | Flat render list, pass filter/sort/order, render step registry (latch + listener for step dumps), vertex layouts, reversed-Z projection, frustum, light picking, and a directional shadow cascade |
| `engine-physics` | core, console, gdx-bullet | no | Bullet dynamics and collision worlds, per-actor capsules, kinematic platforms, and a kinematic character solver |

Planned modules (`engine-ai`, `engine-toon`, `engine-editor`) are specified in [docs/architecture.md](docs/architecture.md). They are not subprojects yet.

## Composite build

From a game repo checked out next to this one, include the build and add only the modules the game uses. The available module coordinates are:

```gradle
// settings.gradle
includeBuild("../jvm-engine")
```

```gradle
dependencies {
    implementation "com.github.SOS-Games.jvm-engine:engine-core:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-console:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-ecs:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-lua:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-mod:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-procgen:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-ui:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-gl:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-3d:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-physics:0.1.0"
}
```

Gradle substitutes those coordinates with the included build. `maven-publish` is on every module, so a tagged JitPack release uses the same coordinates (`com.github.SOS-Games.jvm-engine:<module>:<tag>`). A game does not need to depend on every module shown above.

`engine-ecs` pulls in [SOS-Games/ashley](https://github.com/SOS-Games/ashley) (Apache-2.0, Ashley 1.7.4 by Stefan Bachmann and contributors, plus the SOS-Games changes). The jar's `META-INF/` contains Ashley's `LICENSE` and `NOTICE`. CI resolves `com.github.SOS-Games:ashley:2cf3ca91514f1a052d5439ba1d0e7403a94a77dd` from JitPack. A checkout of that repo next to this one (`../ashley`) is picked up as a composite build. `../ashley-fork` is used only when `../ashley` is absent. Details are in [docs/engine-ecs.md](docs/engine-ecs.md).

## Verify

```bash
./gradlew test
./gradlew build
./gradlew :engine-console:run --args="help"
./gradlew :engine-console:run --args="engine.info"
```

`run` adds the other starter modules to the classpath, so `ecs.stats`, `ecs.systems`, `ecs.entities`, `lua.stats`, `lua.scripts`, `lua.eval`, `mod.list`, `mod.resolve`, `mod.conflicts`, `mod.validate`, `gl.timers`, `gl.textures`, `profile.sections`, `render.passes`, `lights.stats`, `shadows.stats`, `physics.stats`, `physics.bodies`, and `physics.raycast` answer too. Each command prints one JSON object and exits. (`engine-ui` adds `ui.screens` and `ui.layout` once a game binds its probe.)

```bash
./gradlew :engine-console:run --args="lua.stats"
./gradlew :engine-console:run --args="lua.eval return 1+1"
./gradlew :engine-console:run --args="mod.list"
./gradlew :engine-console:run --args="gl.textures"
./gradlew :engine-console:run --args="lights.stats"
./gradlew :engine-console:run --args="shadows.stats"
```

On Windows, use `.\gradlew.bat` in place of `./gradlew`.

License: GNU GPL v3. See [LICENSE](LICENSE).
