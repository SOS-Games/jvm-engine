# AGENTS

Rules for coding agents in **jvm-engine**.

## Docs

Docs are written for coding agents. When a change alters behavior a doc describes, update that doc in the same commit.

- Map and dependency rules: [docs/architecture.md](docs/architecture.md)
- Modules: [docs/engine-core.md](docs/engine-core.md), [docs/engine-console.md](docs/engine-console.md), [docs/engine-ecs.md](docs/engine-ecs.md), [docs/engine-lua.md](docs/engine-lua.md), [docs/engine-mod.md](docs/engine-mod.md), [docs/engine-gl.md](docs/engine-gl.md), [docs/engine-3d.md](docs/engine-3d.md), [docs/engine-physics.md](docs/engine-physics.md)
- Write summaries in plain, human-readable language. Use everyday words where possible and avoid jargon. Keep exact names (files, commands, numbers) only where they help the reader act.

## Modules

Every module except `engine-core` is optional. A game depends only on the modules it uses.

These modules are 2D-safe. They must never depend on `engine-gl`, `engine-3d`, or `engine-physics`:

- `engine-console`
- `engine-ecs`
- `engine-ui`
- `engine-ai`
- `engine-lua`
- `engine-mod`
- `engine-procgen`

`engine-mod` stays on core + `engine-lua`. `engine-editor` stays on `engine-ui`. Do not add a GL, 3D, or physics dependency to either. `engine-physics` depends on core, not on a renderer. `engine-toon` is the module that sits on `engine-3d`. The realistic renderer stays in `jvm-mw`.

Do not create a planned module as an empty subproject. Add it when it has real code, and update [docs/architecture.md](docs/architecture.md) in that commit.

## Console

Every module except `engine-core` registers diagnostic commands with `engine-console`. Commands return structured JSON and work with no GL context. Register a `ConsoleModule` via `ServiceLoader` so the headless CLI can load the command without a compile dependency from `engine-console` back to the module.

## Hot paths

Keep rendering and per-frame update paths allocation-free and flat-array friendly. Use parallel primitive arrays, reused scratch buffers, and index sorts. Maps, builders, and JSON belong on load and debug paths, not per draw or per fixed tick.

## Assets

Never commit proprietary game assets. No Morrowind data, shipped textures, audio, or other title content. This repo is engine code only.

## Build

Java 21, Gradle 9.3.1, libGDX 1.14.0. Run `./gradlew test` before handing work back. Package root is `io.github.sosgames.engine`.

Never loop shell calls to run one Gradle invocation per item (one run per test class, per probe name). Each start forks a fresh single-use daemon, so a loop of 25 items costs about 2 minutes instead of seconds. Batch instead: pass every item to one run (`--tests` with several patterns), and when a probe command takes only one input, extend that command to accept several inputs in a single run rather than looping outside it.
