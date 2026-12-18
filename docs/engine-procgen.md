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
`accretion`, and `place` subpackages). Console commands register from
`io.github.sosgames.engine.procgen.ProcgenConsoleModule`.

## Determinism

The same seed gives the same output. Generation uses one seeded stream
(`SeededRandom`, a seeded `java.util.Random` owned by the caller): there is
no clock and no unseeded `Random` anywhere in generation, so a dungeon is a
pure function of its style, seed, and `LayoutConfig`. The timing fields in
`procgen.stats` are measurements only; they never feed generation.

## Styles

Two layout styles, both behind the `LayoutGenerator` interface in
`Layouts.of(style)`:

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

After either generator, `FeatureHooks` and the `place` pass add stairs
features, traps, loot, lights, spawns, and room markers as `Placement`
data. Placement counts therefore cover the finished dungeon, not just the
layout skeleton.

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
and are loaded by the generators at runtime.

## Using it from a game

```java
import io.github.sosgames.engine.procgen.dungeon.LayoutConfig;
import io.github.sosgames.engine.procgen.dungeon.Layouts;
import io.github.sosgames.engine.procgen.dungeon.common.Dungeon;

Dungeon dungeon = Layouts.of("accretion").generate(LayoutConfig.attached(), 1L);
```

Switching styles is one string: `Layouts.of("corridor")` with
`LayoutConfig.standard()`, or `Layouts.of("accretion")` with
`LayoutConfig.attached()` for the default pairing.
