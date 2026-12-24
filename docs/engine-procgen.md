# engine-procgen

Seeded 2D dungeon layouts plus placements, as plain data. No renderer, no
scene graph, no draw calls: a game reads the finished `Dungeon` (tile grid,
rooms, corridors, placements, stairs) and builds whatever it needs from it.

Depends only on `engine-core` and `engine-console`. It does not depend on
`engine-gl`, `engine-3d`, `engine-physics`, or `engine-ecs`, so it stays
2D-safe and runs headless. Coordinates:
`com.github.SOS-Games.jvm-engine:engine-procgen:0.1.0`.

Package root: `io.github.sosgames.engine.procgen`. The generators live in
`io.github.sosgames.engine.procgen.dungeon` (`common`, `corridor`,
`accretion`, `template`, and `place` subpackages). Console commands register
from `io.github.sosgames.engine.procgen.ProcgenConsoleModule`.

## Determinism

The same seed gives the same output. Generation draws only from seeded
streams (`SeededRandom`, a seeded `java.util.Random` owned by the caller;
multi-stream generators derive theirs with `SeedStreams`): there is no
clock and no unseeded `Random` anywhere in generation, and no iteration over
unordered collections where order could affect the result, so a dungeon is a
pure function of its style, seed, and configuration. The timing fields in
`procgen.stats` are measurements only; they never feed generation.

## Styles

Three layout styles, behind the `LayoutGenerator` interface:

- `corridor` — `CorridorNetworkGenerator`: rejection-sampled rooms with a
  buffer check, a minimum spanning tree over room centres (Kruskal), then
  A* corridors (`CorridorRouter`), shortcut loops, and a minimum corridor
  tile count. Its preset is `LayoutConfig.standard()` (50×30, 15 rooms,
  fixed 3×3 rooms, 5-tile buffer, 0.2 loop ratio).
- `accretion` — `AccretionGenerator` (the default): attached rooms grown
  room by room with shared walls, courtyards, rock pockets, dead-end
  handling, optional caves, pillars, alcoves, partitions, hazards, vaults,
  and stair placement. Its preset is `LayoutConfig.attached()` (64×64,
  variable room sizes, floor-ratio stop).
- `template` — `TemplateStitchGenerator`: authored rectangular room
  templates stitched together connector to connector (see below). It needs
  a caller-supplied template library, so it is used programmatically as
  `Layouts.of("template", stitchConfig)`; the single-argument
  `Layouts.of("template")` fails with a clear error. The console commands
  and the `printMap` task do not expose it, because they have no library to
  give it.

`Layouts.of(style)` serves `corridor` and `accretion`;
`Layouts.of(style, stitchConfig)` additionally serves `template`. The
default style stays `accretion`.

After the `corridor` and `accretion` generators, `FeatureHooks` and the
`place` pass add stairs features, traps, loot, lights, spawns, and room
markers as `Placement` data. Placement counts therefore cover the finished
dungeon, not just the layout skeleton. The `template` generator does not
run those passes: it returns the stitched grid, rooms, graph, and stairs,
and leaves placements empty for the caller (or a later game-side pass) to
fill.

## Layered grids, cell flags, and room tags

`TileGrid` is multi-layer without breaking the single-layer API. The floor
layer is the existing cell array, so `get`/`set` stay zero-overhead.
`TileLayer.OBSTACLE` and `TileLayer.CEILING` are lazily allocated on first
write and read back as `TileGrid.EMPTY_LAYER` (-1, distinct from `WALL` = 0)
when never written.

Each cell also carries an `int` flag mask, allocated lazily the same way.
Reserved low bits, all with generic placement meanings: `FLAG_NO_SPAWN`,
`FLAG_NO_HAZARD`, `FLAG_NO_PICKUP`, `FLAG_NO_DIG`, `FLAG_OPEN_CEILING`, and
`FLAG_PROTECTED`. Bits 16–31 are free for game-specific tags. Accessors:
`getFlags`/`hasFlag`/`addFlags`/`clearFlags`/`setFlags`, plus
`hasOptionalLayers()`/`hasFlags()` for fast checks.

`Room` optionally carries caller-defined `Set<String>` tags (`tags()`,
`hasTag(String)`; empty by default, existing constructors unchanged), for
labels like `"start"`, `"exit"`, or a template's roles.

`SeedStreams` splits one run seed into independent named streams
(`deriveSeed(runSeed, name)`, `deriveSeed(runSeed, name, floorIndex)`,
`forStream(...)`) by FNV-1a over the stream name plus a SplitMix64
finalizer, so floor N never depends on how many values earlier floors drew.

## Room templates

Templates are JSON rectangles with layered cells, doorway connectors, and
nested subroom slots. Nothing game-specific lives here: roles are
caller-defined strings, and the engine ships no authored templates (the
synthetic ones under `src/test/resources/templates/` are test fixtures).

```json
{
  "id": "hall_cross",
  "width": 9, "height": 7,
  "roles": ["normal", "junction"],
  "weight": 2,
  "allowRotate": true, "allowMirror": false,
  "legend": {
    "#": { "floor": "WALL" },
    ".": { "floor": "ROOM_FLOOR" },
    "D": { "floor": "DOOR" },
    "~": { "floor": "WATER", "flags": ["NO_SPAWN", "NO_HAZARD"] },
    "O": { "floor": "ROOM_FLOOR", "ceiling": "EMPTY", "flags": ["OPEN_CEILING"] }
  },
  "rows": ["####D####", "#.......#", "#..O~O..#", "D.......D",
           "#..O~O..#", "#.......#", "####D####"],
  "connectors": [
    { "id": "n", "edge": "NORTH", "offset": 4, "width": 1, "required": false }
  ],
  "subroomSlots": [
    { "id": "nook", "x": 2, "y": 2, "width": 5, "height": 3,
      "role": "nook", "optional": true }
  ],
  "metadata": {}
}
```

- `legend` maps one character to a floor tile (required) plus optional
  obstacle/ceiling tiles (`"EMPTY"` = explicit `EMPTY_LAYER`) and flag
  names. Optional `obstacleRows`/`ceilingRows`/`flagRows` grids choose the
  per-layer legend entry per cell; without them the base `rows` entry
  supplies every layer. Flags are the union of the base and flag-row
  entries.
- A connector is a doorway span on one edge (`NORTH`/`SOUTH`/`EAST`/`WEST`,
  `offset`, `width`, optional `group` matching key, optional `required`).
  Connectors pair when edges face each other, widths match, and groups
  match (empty matches any).
- `TemplateLibrary.load(...)` reads JSON strings, a directory of `.json`
  files, or classpath resources; templates come back sorted by `id` and
  indexed by role. Loading validates strictly (dimensions, legend coverage,
  connector spans, slot bounds and overlaps, duplicate ids) and names the
  template in every error. JSON is read by a small strict internal parser;
  there is no JSON dependency.
- `TemplateTransform` rotates and mirrors templates (grids, connectors,
  slots together); four quarter turns return the original exactly. A
  template only transforms when its `allowRotate`/`allowMirror` flags say
  so (subroom slots must also allow it).

`TemplateStitchConfig` (builder) carries the library plus knobs:
`startRole` (default `"start"`), `fillRoles` (default `["normal"]`),
optional `exitRole`, `minRooms`/`maxRooms` (0 max falls back to
`LayoutConfig.roomCount`), `maxSubroomDepth` (default 3, hard cap 16),
`maxAttemptsPerFrontier` (default 64), `sealUnusedConnectors` (default
true), `connectDisjointFallback`, `placementRules`, and `borderMargin`
(default `LayoutConfig.rockBorder`).

Stitching places one start template, then repeatedly pairs a frontier
connector with a weighted-random compatible template from the fill roles
(Placement tries random attempts first, then an exhaustive scan).
Rooms share the wall seam at the paired connector and never overwrite each
other's interiors; placements stay inside the border margin. Unpaired
optional connectors are sealed (`DOOR` becomes `WALL`); an unpaired
`required` connector fails generation with `IllegalStateException`.
Subroom slots then resolve recursively: a child template matching the
slot's role is blitted into the slot (top-left aligned, parent border kept
outside the slot), the parent room is tagged `"subroom"`, and an
unresolvable required slot fails while an optional one leaves the parent
tiles alone. With `connectDisjointFallback`, if stitching leaves fewer
than `minRooms` rooms, disconnected rooms are bridged with L corridors.
Stairs come from the shared `EntranceExitPlacer` under the configured
`PlacementRules`.

## Shared start/exit placement

`EntranceExitPlacer` (in `common`) places `STAIRS_UP` in the first open
room and `STAIRS_DOWN` in the room furthest along the room graph, skipping
secret/locked rooms. `PlacementRules` adds optional constraints: clearance
radius around the stair cell, excluded start/exit room tags, opposite-
quadrant preference, minimum graph hops, border buffer, and same-room
fallback — each falling back cleanly when nothing qualifies. Defaults
reproduce the original stair placement exactly; `accretion/StairPlacer` is
a thin forwarding wrapper. `ConnectivityReport` checks placed stairs for
bounds/openness, start-room border safety, and reachability of every
non-secret, non-locked room.

## Console commands

All commands return structured JSON and run headless.

- `procgen.styles` lists the styles (`corridor`, `accretion`) and the
  default (`accretion`).
- `procgen.dungeon --style corridor|accretion --seed N` generates one
  dungeon and returns the style, seed, size, room count, corridor count,
  placement count, counts by placement type, and the ASCII map. Style and
  seed also work as bare positionals (`procgen.dungeon corridor 1`).
  Optional config overrides sit on top of the style preset:
  `--width`, `--height`, `--rooms`, `--min-room-width`,
  `--max-room-width`, `--min-room-height`, `--max-room-height`,
  `--buffer` (or `--room-buffer`), and `--loop-ratio`. Flag forms
  `--key value`, `--key=value`, and `key=value` are all accepted; unknown
  arguments and unknown styles fail with an error object.
- `procgen.stats --style <style> --from A --to B` generates every seed in
  the inclusive range (default 1–5, maximum 1000 seeds; `--count N` counts
  seeds from `--from`) with the same optional config overrides, and returns
  per-seed room, corridor, and placement counts plus generation timing
  (`millis` per seed, `totalMillis`, and `avgMillis`).

Headless example (loads every module through ServiceLoader):

```
gradlew :engine-console:run --args="procgen.dungeon --style corridor --seed 42"
```

## printMap task

```
gradlew :engine-procgen:printMap --args="--style corridor --seed 42"
gradlew :engine-procgen:printMap --args="--style accretion --seed 1 --width 80 --height 80"
```

`--style` is `corridor` or `accretion` (default: the default style).
`--seed` is required. The corridor style also accepts `--width`,
`--height`, `--rooms`, `--min-room-width`, `--max-room-width`,
`--min-room-height`, `--max-room-height`, `--buffer`, and `--loop-ratio`;
positional arguments after `--args` are read as width, height, then rooms.

Output is the style/seed/rooms/corridors header line followed by the ASCII
map (`#` wall, `.` floor, `,` corridor, plus placement and stair marks).
Golden maps under `src/test/resources/golden` pin the exact output for
fixed seeds.

## Resources

`placement.json` (placement tuning) and `vaults/alcove.json`,
`vaults/pillar.json`, and `vaults/pool.json` ship on the module classpath
and are loaded by the generators at runtime. Room templates are never
shipped: games supply their own `TemplateLibrary`; the synthetic templates
under `src/test/resources/templates/` exist only for tests.

## Using it from a game

```java
import io.github.sosgames.engine.procgen.dungeon.LayoutConfig;
import io.github.sosgames.engine.procgen.dungeon.Layouts;
import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;

Dungeon dungeon = Layouts.of("accretion").generate(LayoutConfig.attached(), 1L);
```

Switching styles is one string: `Layouts.of("corridor")` with
`LayoutConfig.standard()`, or `Layouts.of("accretion")` with
`LayoutConfig.attached()` for the default pairing. For authored rooms:

```java
import io.github.sosgames.engine.procgen.dungeon.template.TemplateLibrary;
import io.github.sosgames.engine.procgen.dungeon.template.TemplateStitchConfig;

TemplateLibrary library = TemplateLibrary.loadDirectory(Path.of("rooms"));
TemplateStitchConfig stitch = TemplateStitchConfig.builder(library)
        .startRole("start")
        .fillRoles(List.of("normal", "junction"))
        .exitRole("exit")
        .maxRooms(12)
        .build();
Dungeon dungeon = Layouts.of("template", stitch).generate(LayoutConfig.attached(), 1L);
```
