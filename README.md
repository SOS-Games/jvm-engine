# jvm-engine

Shared GPLv3 Java engine for SOS-Games. Java 21, Gradle 9.3.1, libGDX 1.14.0.

`jvm-mw`, `jvm-dungeon-crawler`, and the toon tank game take the 3D modules they need. `cygnus-engine` can depend on the 2D-safe modules and skip GL, 3D, and physics. The realistic renderer stays in `jvm-mw`.

## Modules

| Module | Depends on | 2D-safe | Role |
| --- | --- | --- | --- |
| `engine-core` | — | yes | Version, fixed timestep, profiler, debug vars |
| `engine-console` | core | yes | Command registry, JSON results, headless CLI |
| `engine-ecs` | core, console, [ashley](https://github.com/SOS-Games/ashley) | yes | Ashley ECS beside an existing scene graph |
| `engine-lua` | core, console | yes | Sandboxed Lua 5.2 scripts |
| `engine-mod` | lua, core, console | yes | Layered VFS, mod load order, Lua entry scripts |
| `engine-gl` | core, console | no | Render targets, shader variants, state cache, GPU timers |
| `engine-3d` | gl, core, console | no | Flat render list and ordered render passes |
| `engine-physics` | core, console, gdx-bullet | no | Headless Bullet collision world and a kinematic character solver |

Planned modules (`engine-ui`, `engine-ai`, `engine-procgen`, `engine-toon`, `engine-editor`) are specified in [docs/architecture.md](docs/architecture.md). They are not subprojects yet.

## Composite build

From a game repo checked out next to this one:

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
    implementation "com.github.SOS-Games.jvm-engine:engine-gl:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-3d:0.1.0"
    implementation "com.github.SOS-Games.jvm-engine:engine-physics:0.1.0"
}
```

Gradle substitutes those coordinates with the included build. `maven-publish` is on every module, so a later JitPack release uses the same coordinates (`com.github.SOS-Games.jvm-engine:<module>:<tag>`).

`engine-ecs` pulls in [SOS-Games/ashley](https://github.com/SOS-Games/ashley) (Apache-2.0, Ashley 1.7.4 by Stefan Bachmann and contributors, plus the SOS-Games changes). The jar's `META-INF/` contains Ashley's `LICENSE` and `NOTICE`. CI resolves `com.github.SOS-Games:ashley:2cf3ca91514f1a052d5439ba1d0e7403a94a77dd` from JitPack. A checkout of that repo next to this one (`../ashley`) is picked up as a composite build. `../ashley-fork` is used only when `../ashley` is absent. Details are in [docs/engine-ecs.md](docs/engine-ecs.md).

## Verify

```bash
./gradlew test
./gradlew build
./gradlew :engine-console:run --args="help"
./gradlew :engine-console:run --args="engine.info"
```

`run` adds the other starter modules to the classpath, so `ecs.stats`, `ecs.systems`, `ecs.entities`, `lua.stats`, `lua.scripts`, `lua.eval`, `mod.list`, `mod.resolve`, `mod.conflicts`, `mod.validate`, `gl.timers`, `profile.sections`, `render.passes`, `physics.stats`, `physics.bodies`, and `physics.raycast` answer too. Each command prints one JSON object and exits.

```bash
./gradlew :engine-console:run --args="lua.stats"
./gradlew :engine-console:run --args="lua.eval return 1+1"
./gradlew :engine-console:run --args="mod.list"
```

License: GNU GPL v3. See [LICENSE](LICENSE).
