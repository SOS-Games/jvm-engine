# engine-physics

Package `io.github.sosgames.engine.physics`. Depends on `engine-core`, `engine-console`, and `com.badlogicgames.gdx:gdx-bullet:1.14.0`. Not 2D-safe. No dependency on `engine-gl`, `engine-3d`, `engine-ecs`, or `engine-toon`.

Headless collision and rigid bodies. A game copies transforms out. Nothing in this module draws. Morrowind land, NIF cooking, and actor rules stay in the game.

## Types

- `PhysicsWorld` — Bullet dynamics world (configuration, dispatcher, dbvt broadphase, sequential impulse solver). `addObject` tracks a body the caller still disposes. `addTriangles` cooks a static mesh this world disposes. `addBox` builds a box this world disposes. `sweepCenters`, `deepest`, `ray`, and `blocked` are the queries a character reuses. Scratch vectors and the sweep, ray, and contact callbacks live for the process and are not reentrant.
- `CapsuleCache` — one `btCapsuleShape` per `(radius, height)` inside a world. Characters share a size. The last unbind disposes it. `World.dispose` drops whatever is left. Unbind every character before dispose.
- `BodyConfig` — friction, restitution, damping, sleep thresholds, CCD, group, mask, and whether a mass-zero body is a kinematic platform.
- `CharacterSettings` — capsule height and radius, eye height, step up/down, ground offset, gravity, margin, slice length, max slice time, max slope in degrees, ray length, the height a ground ray starts above the feet, how far a ceiling probe looks, and the filter group, mask, and slope-ray mask. `setPush` and `setDebrisMass` are optional. The game passes these. None of them are named for Morrowind.
- `CharacterMotor` — kinematic move. `groundId()` reports the physics id of the body the last ground refresh stood on (0 = terrain/none), so games can answer standing-on queries without solver changes. Sweep, slide along a corner, and when two walls meet in an upright line slide on one wall so a door frame does not cancel the step. Step up when the raised path is clear, snap down, recover out of a small overlap, and refuse a slice that would start inside a wall. A capsule already embedded at the slice start (astride a groundcover patch sheet, say) is allowed to move on instead of freezing; recover then pushes it back out. A ceiling lower than the standing capsule uses a shorter sweep, so a sideways step can leave the pinch. A walkable slope keeps the rest of the slice along the surface, so a longer step is not cut down to the first contact. A long frame is split by distance and by time. `move` records slice count and time on the world.
- `PushReport` — set by the last `move`. `pushed` means a kinematic body overlapped the capsule. `blocked` means a sweep stopped that push before the character was clear. `x`, `y`, `z` are the eye after the move.
- `CollisionFilter` — a group and a mask. Plain ints.
- `SweepHit` — one reused sweep or contact.
- `PhysicsProbe` — world the console reads. `bind(null)` clears it.

## Shape ownership

`initNatives(radius, height)` loads Bullet and checks the radius and height. It does not keep a capsule. Each `CharacterMotor.bind` takes a shape from that world's cache. The same radius and height share one shape; `cacheHits` counts the reuse. `bind(null)` releases it. A world does not share shapes with another world, so unloading a cell can dispose them. The cylinder length is `height - 2 * radius`.

The player in `jvm-mw` is not a collision object. `setSolid(true)` adds a kinematic capsule other sweeps can hit, and that body does not own the cached shape. Two solid actors of different sizes stop at the sum of their radii. Identical sizes still share one shape.

## Step

`setStep(fixedTimeStep, maxSubSteps)` replaces the loop. The default is 1/60 s and 8 steps. `setGravity` is the rigid-body gravity. It is not the character's gravity.

`step(frameSeconds)` does nothing when the world has no dynamic bodies, and records 0 substeps. Otherwise `FixedStepLoop` calls Bullet `stepSimulation` once per tick, at most `maxSubSteps`, and drops the leftover time. `readTransform(id, matrix)` copies the pose Bullet stored. The matrix belongs to the caller. `getLinearVelocity` allocates, so the world copies it into the tracked row during `step` and the console reads that copy.

`CharacterMotor.move` also writes `stepMs` and `substeps`. Whichever ran last is what the console shows.

## Kinematic bodies

`addBox(..., mass 0, config.kinematic = true)` is a platform. It does not sleep. Call `setKinematicTarget(id, matrix, dt)` once per tick with the pose the object should have now. The world keeps the previous matrix, sets the new one, and derives linear and angular velocity from that delta. A second target before the next `move` or `step` replaces the previous delta.

`jvm-mw` doors and taken items are not this. They stay static collision objects moved by `syncFollowers`.

## Character and platforms

Default `pushImpulse` is 0 and `debrisMass` is 1. A dynamic body at or under that mass is parked out of the character's sweeps, contacts, and rays, so a pebble does not stall the walk. Heavier bodies still block. `setPush(impulse, maxMass)` shoves a dynamic body the sweep hits when the impulse is above 0. The character still stops on that hit. The box moves on the next `step`.

When the ground under the feet is a platform that moved this tick, the character is carried with the platform's translation and rotation before the normal sweep. The offset from the platform origin is rotated by the change in orientation. Other platforms that moved and overlap the capsule push the character along the platform's translation by the contact depth. That push sweeps through the rest of the world and ignores the platform, so a static wall can stop it short. `PushReport.blocked` is set in that case. The character is left along the push, not teleported out through the wall. Depenetration after that ignores platforms that moved this tick, so it does not shove the character back through the mover.

## Commands

| Name | Data |
| --- | --- |
| `physics.stats` | `{bound, bodies, shapes, cacheHits, dynamic, kinematic, sleeping, stepMs, substeps}` |
| `physics.bodies` | `{bound, bodies[]}` of `{id, type, group, mask, x, y, z, mass, sleeping, vx, vy, vz, radius, height}` |
| `physics.raycast` | `x y z x y z [group mask]` → `{bound, hit}` and, when it hits, `fraction`, point, normal. Six numbers use the world's ray filter. Eight numbers use that call's group and mask. |

`type` is `static`, `kinematic`, `dynamic`, or `character`. A character row is the bound motor, even when it is not a solid body. Unbound is `ok: true` and `bound: false`. A bound `physics.raycast` with the wrong number of numbers fails.

## Games

`jvm-mw` keeps land heightfields and NIF triangle cooking in `BulletWorld`. It builds a `CharacterSettings` from the OpenMW step (34), drop (62), slope (46°), ground offset (1), gravity (627), capsule (128×30), and eye (96), then calls `CharacterMotor.move`. It does not call `step`, `setSolid`, or `setPush`. Doors, taken items, and NPC foot snaps stay in the viewer. NPC sizes are unchanged.

Animated collision (a NIF controller, a Lua-moved platform, a lift) would be a kinematic body from the triangles the game already cooks, then `setKinematicTarget` with that node's world matrix each frame. The motor can ride it or be pushed by it. That wiring is not in the viewer yet.

## Hot path

`move`, sweep, contact, and ray reuse their vectors and callbacks. `step` returns immediately when `dynamic` is 0. Do not allocate a shape or a JSON buffer inside `move`. Cooking a mesh, creating a body, and the console are allowed to allocate.
