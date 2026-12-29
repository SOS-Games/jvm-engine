package io.github.sosgames.engine.physics;

import com.badlogic.gdx.math.Vector3;

import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.Json;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Capsule against a few triangles. No window. The sizes are passed in;
 * they are not baked into the motor.
 */
class CharacterMotorTest {
    private static final float DT = 1f / 60f;
    private static final int GROUP = 1;

    private PhysicsWorld world;
    private CharacterMotor motor;
    private CharacterSettings settings;

    @BeforeEach
    void world() {
        settings = new CharacterSettings(128f, 30f, 96f, 34f, 62f, 1f, 627f, 0.2f, 16f, 1f / 30f, 46f, 8192f, 512f,
            256f, GROUP, GROUP, GROUP);
        PhysicsWorld.initNatives(settings.radius(), settings.height());
        world = new PhysicsWorld();
        world.setRayFilter(new CollisionFilter(GROUP, GROUP));
        motor = new CharacterMotor(settings);
        motor.bind(world);
        PhysicsProbe.bind(world);
    }

    @AfterEach
    void done() {
        PhysicsProbe.bind(null);
        motor.bind(null);
        world.dispose();
    }

    @Test
    void slidesAlongAWallWithoutPenetrating() {
        floor();
        wall(40f);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 40; i++) {
            motor.move(eye, 12f, 0f, 10f, DT);
            assertTrue(eye.x < 40f - 10f, "inside the wall at x=" + eye.x + " z=" + eye.z);
        }
        assertTrue(eye.z > 80f, "did not slide, z=" + eye.z);
    }

    @Test
    void jumpApexInsideStepDownFallsGradually() {
        floor();
        Vector3 eye = stand(0f, 0f);
        motor.move(eye, 0f, 0f, 0f, DT);
        float vel = 273f;
        float apexFeet = 0f;
        float prevFeet = eye.y - settings.eyeHeight();
        float worstDrop = 0f;
        for (int i = 0; i < 120; i++) {
            float dy = 0f;
            if (vel > 0f) {
                dy = vel * DT;
                vel -= 627f * DT;
                if (vel < 0f) {
                    vel = 0f;
                }
            }
            motor.move(eye, 0f, dy, 0f, DT);
            float feet = eye.y - settings.eyeHeight();
            apexFeet = Math.max(apexFeet, feet);
            worstDrop = Math.max(worstDrop, prevFeet - feet);
            prevFeet = feet;
        }
        assertTrue(apexFeet > 40f, "jump did not rise, apex feet=" + apexFeet);
        assertTrue(worstDrop < 20f, "feet teleported on fall, worst drop=" + worstDrop);
        assertTrue(motor.onGround(), "did not land, feet=" + prevFeet);
        assertTrue(Math.abs(prevFeet) < 4f, "landed off floor, feet=" + prevFeet);
    }

    @Test
    void largeStepDoesNotTunnelAThinWall() {
        floor();
        wall(40f);
        Vector3 eye = stand(0f, 0f);
        motor.move(eye, 500f, 0f, 0f, 0.5f);
        assertTrue(eye.x < 40f - 10f, "long frame crossed the wall at x=" + eye.x);
    }

    @Test
    void stepsUpUnderTheLimitAndNotAboveIt() {
        floor();
        box(50f, 900f, 20f);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 40; i++) {
            motor.move(eye, 12f, 0f, 0f, DT);
        }
        assertTrue(eye.y > settings.eyeHeight() + 10f, "did not mount the low step, y=" + eye.y + " x=" + eye.x);
        assertTrue(eye.x > 80f, "did not walk onto the low step, x=" + eye.x);

        world.dispose();
        world = new PhysicsWorld();
        world.setRayFilter(new CollisionFilter(GROUP, GROUP));
        motor.bind(world);
        floor();
        box(50f, 900f, 80f);
        eye = stand(0f, 0f);
        for (int i = 0; i < 40; i++) {
            motor.move(eye, 12f, 0f, 0f, DT);
            assertTrue(eye.x < 50f, "climbed the tall step at x=" + eye.x + " y=" + eye.y);
            assertTrue(eye.y < settings.eyeHeight() + 20f, "rose onto the tall step at y=" + eye.y);
        }
    }

    @Test
    void longerStepStaysFasterUpAWalkableSlope() {
        // About 22 degrees. A short step and a three-times-longer step, like walk and shift.
        slope(-80f, 0f, 500f, 220f, -80f, 80f);
        Vector3 eye = stand(0f, 0f);
        eye.y = 40f + settings.eyeHeight();
        motor.move(eye, 0f, 0f, 0f, DT);
        Vector3 walk = new Vector3(eye);
        motor.move(walk, 12f, 0f, 0f, DT);
        Vector3 sprint = new Vector3(eye);
        motor.move(sprint, 36f, 0f, 0f, DT);
        float walkDx = walk.x - eye.x;
        float sprintDx = sprint.x - eye.x;
        assertTrue(walkDx > 4f, "walk did not climb, x=" + walk.x + " y=" + walk.y);
        assertTrue(sprint.y > walk.y, "longer step did not climb higher, y=" + sprint.y + " vs " + walk.y);
        assertTrue(sprintDx > walkDx * 2f, "longer step was not faster, walk=" + walkDx + " sprint=" + sprintDx);
    }

    @Test
    void slidesThroughTheGapBesideAnOpenDoor() {
        floor();
        // Leaf on +Z, ending at x=20. Frame further along +X, only up to z=10.
        // The open mouth is the gap between those two edges.
        world.addTriangles(quad(-80f, 0f, 34f, 20f, 0f, 34f, 20f, 300f, 34f, -80f, 300f, 34f), true, GROUP, GROUP);
        world.addTriangles(quad(140f, 0f, -80f, 140f, 0f, 10f, 140f, 300f, 10f, 140f, 300f, -80f), true, GROUP, GROUP);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 80; i++) {
            motor.move(eye, 12f, 0f, 4f, DT);
        }
        assertTrue(eye.x > 160f, "did not get through the doorway, x=" + eye.x + " z=" + eye.z);
    }

    @Test
    void staysOutOfAClosedDoorCorner() {
        floor();
        // The leaf and the frame meet. The corner is solid; the step must not tunnel.
        world.addTriangles(quad(-80f, 0f, 34f, 80f, 0f, 34f, 80f, 300f, 34f, -80f, 300f, 34f), true, GROUP, GROUP);
        world.addTriangles(quad(80f, 0f, -80f, 80f, 0f, 34f, 80f, 300f, 34f, 80f, 300f, -80f), true, GROUP, GROUP);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 40; i++) {
            motor.move(eye, 12f, 0f, 4f, DT);
        }
        assertTrue(eye.x < 55f, "tunneled the closed corner, x=" + eye.x + " z=" + eye.z);
        assertTrue(eye.z < 10f, "tunneled the closed corner, x=" + eye.x + " z=" + eye.z);
    }

    @Test
    void climbsAWalkableRampThatPassesThroughTheCapsule() {
        floor();
        // About 45 degrees, like the dock stairs. The standing capsule overlaps the slope.
        slope(0f, 16f, 180f, 196f, -40f, 40f);
        Vector3 eye = stand(-10f, 0f);
        motor.move(eye, 0f, 0f, 0f, DT);
        float startY = eye.y;
        for (int i = 0; i < 30; i++) {
            motor.move(eye, 16f, 0f, 0f, DT);
        }
        assertTrue(eye.x > 40f, "did not move onto the ramp, x=" + eye.x);
        assertTrue(eye.y > startY + 30f, "did not climb, y=" + eye.y + " x=" + eye.x);
    }

    @Test
    void noGravitySlideDoesNotRatchetUpASteepFace() {
        floor();
        slope(30f, 0f, 35f, 90f, -40f, 40f);
        settings.setGravityScale(0f);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 40; i++) {
            motor.move(eye, 12f, 0f, 0f, DT);
            assertTrue(eye.y < settings.eyeHeight() + 20f,
                "ratcheted up the face at y=" + eye.y + " x=" + eye.x);
        }
    }

    @Test
    void stopsOnASlopeSteeperThanTheLimit() {
        floor();
        slope(30f, 0f, 60f, 90f, -40f, 40f);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 40; i++) {
            motor.move(eye, 12f, 0f, 0f, DT);
            assertTrue(eye.y < settings.eyeHeight() + 20f, "climbed the steep slope at y=" + eye.y + " x=" + eye.x);
        }
    }

    @Test
    void walksOutFromUnderALowCeiling() {
        floor();
        world.addTriangles(quad(0f, 100f, -80f, 400f, 100f, -80f, 400f, 100f, 80f, 0f, 100f, 80f), true, GROUP, GROUP);
        // Slope rays stay off, matching an interior: the ceiling is not a height map.
        CharacterSettings low = new CharacterSettings(128f, 30f, 96f, 34f, 62f, 1f, 627f, 0.2f, 16f, 1f / 30f, 46f,
            8192f, 512f, 256f, GROUP, GROUP, 0);
        CharacterMotor walker = new CharacterMotor(low);
        walker.bind(world);
        Vector3 eye = new Vector3(80f, low.groundOffset() + low.eyeHeight(), 0f);
        walker.move(eye, 0f, 0f, 0f, DT);
        float start = eye.x;
        for (int i = 0; i < 20; i++) {
            walker.move(eye, -20f, 0f, 0f, DT);
        }
        assertTrue(eye.x < start - 40f, "could not leave the low ceiling, x=" + eye.x);
        assertTrue(eye.y > 40f, "fell through the floor at y=" + eye.y);
        walker.bind(null);
    }

    @Test
    void settlesInAPocketInsteadOfOscillating() {
        // Tradehouse corner, distilled: a flat wall at z=40 and an angled face
        // closing a shallow pocket. Pressing diagonally into the pocket at run
        // speed must stop cleanly. The old per-iteration nudge shoved the
        // capsule between the faces forever (position alternating, velocity
        // never zero) while the player held the key.
        floor();
        // Slightly tilted flat wall (like the tapestry surface); the angled face
        // normal (0.906,0,-0.423) closes the pocket from the west.
        world.addTriangles(quad(-200f, 0f, 22f, 200f, 0f, 58f, 200f, 300f, 58f, -200f, 300f, 22f), true, GROUP,
            GROUP);
        world.addTriangles(quad(-24f, 0f, 18f, 52f, 0f, -145f, 52f, 300f, -145f, -24f, 300f, 18f), true, GROUP,
            GROUP);
        // Seat slab behind the angled face, top just above step-up height, as in
        // the tradehouse stool whose edge was the second contact in the cycle.
        world.addTriangles(quad(-60f, 42f, -10f, 0f, 42f, -10f, 0f, 42f, 40f, -60f, 42f, 40f), true, GROUP, GROUP);
        // Start sliding along the flat wall from the east, as in the tradehouse:
        // the cycle needs the wall contact first, then the angled face.
        Vector3 eye = stand(150f, 23.5f);
        for (int i = 0; i < 120; i++) {
            motor.move(eye, -3.72f, 0f, 2.46f, DT);
        }
        float settledX = eye.x;
        float settledZ = eye.z;
        assertTrue(motor.onGround(), "lost the ground in the pocket at " + settledX + "," + settledZ);
        assertTrue(Math.abs(motor.lastVx()) < 1f && Math.abs(motor.lastVz()) < 1f,
            "still jittering in the pocket, vel=" + motor.lastVx() + "," + motor.lastVz());
        for (int i = 0; i < 30; i++) {
            motor.move(eye, -3.72f, 0f, 2.46f, DT);
        }
        assertEquals(settledX, eye.x, 1e-3f);
        assertEquals(settledZ, eye.z, 1e-3f);
        // Backing out of the pocket must work at the same speed.
        for (int i = 0; i < 60; i++) {
            motor.move(eye, 3.72f, 0f, -2.46f, DT);
        }
        assertTrue(eye.x > settledX + 20f, "could not leave the pocket, x=" + eye.x + " z=" + eye.z);
    }

    @Test
    void recoversFromASlightOverlap() {
        floor();
        wall(40f);
        Vector3 eye = stand(40f - settings.radius() + 1f, 0f);
        float start = eye.x;
        motor.move(eye, 0f, 0f, 0f, DT);
        assertTrue(eye.x < start, "stayed inside the wall at x=" + eye.x);
        assertTrue(eye.x + settings.radius() < 40f + 1f, "crossed through the wall at x=" + eye.x);
        assertTrue(eye.y > 40f, "fell through the floor at y=" + eye.y);
    }

    @Test
    void walksOutWhenEmbeddedInAPatchSkirt() {
        // A vertical terrain-patch skirt through the capsule center: the standing
        // capsule starts embedded in the sheet (overlapping groundcover patches do
        // this in the wild). Horizontal moves must still escape instead of freezing.
        floor();
        world.addTriangles(quad(0f, -100f, -400f, 0f, -100f, 400f, 0f, 400f, 400f, 0f, 400f, -400f), true, GROUP,
            GROUP);
        Vector3 eye = stand(0f, 0f);
        for (int i = 0; i < 60; i++) {
            motor.move(eye, 10f, 0f, 0f, DT);
        }
        assertTrue(eye.x > 50f, "stayed embedded at x=" + eye.x);
    }

    @Test
    void walksOffAFloorEdge() {
        // Floor only east of x=0, like a heightfield slab at a cell border whose
        // neighbor tile has not cooked yet. Walking west must cross the edge and
        // fall, not stop at the sheet edge as if it were a wall.
        world.addTriangles(quad(0f, 0f, -400f, 400f, 0f, -400f, 400f, 0f, 400f, 0f, 0f, 400f), true, GROUP, GROUP);
        Vector3 eye = stand(60f, 0f);
        for (int i = 0; i < 120; i++) {
            motor.move(eye, -12f, 0f, 0f, DT);
        }
        assertTrue(eye.x < -20f, "stopped at the edge x=" + eye.x);
        assertTrue(eye.y < settings.eyeHeight() + settings.groundOffset(), "did not fall, y=" + eye.y);
    }

    @Test
    void gravityScaleZeroHoldsAltitude() {
        // Slice 1 (batch next24) E1a/E1b: gravityScale 0 suppresses the
        // gravity loop (CharacterMotor dy<=0 branch), so an airborne eye
        // holds altitude; the gravity-on twin falls. Start 400 above the
        // standing eye (feet 401 over the floor at 0, well past the 62
        // step-down snap). 60 frames at DT = 1s; gravity 627 falls about
        // 0.5*627*1^2 = 313 in that second, still clear of the floor.
        floor();
        settings.setGravityScale(0f);
        assertEquals(0f, settings.gravityScale(), 1e-6f);
        Vector3 eye = stand(0f, 0f);
        eye.y += 400f;
        float startY = eye.y;
        for (int i = 0; i < 60; i++) {
            motor.move(eye, 0f, 0f, 0f, DT);
        }
        assertEquals(startY, eye.y, 1f);

        settings.setGravityScale(1f);
        assertEquals(1f, settings.gravityScale(), 1e-6f);
        Vector3 falling = stand(0f, 0f);
        falling.y += 400f;
        for (int i = 0; i < 60; i++) {
            motor.move(falling, 0f, 0f, 0f, DT);
        }
        assertTrue(falling.y < startY - 100f, "gravity-on twin did not fall, y=" + falling.y);
    }

    @Test
    void consoleReportsBodiesAndAnUnboundWorld() {
        floor();
        CommandRegistry registry = new CommandRegistry();
        new PhysicsConsoleModule().register(registry);
        Json.Obj stats = data(registry, "physics.stats");
        assertTrue(stats.bool("bound"));
        assertEquals(0, stats.lng("dynamic"));
        assertEquals(0, stats.lng("kinematic"));
        assertTrue(stats.lng("bodies") >= 1);
        assertTrue(stats.lng("shapes") >= 1);

        Json.Obj bodies = data(registry, "physics.bodies");
        Json.Obj body = null;
        Json.Arr rows = bodies.arr("bodies");
        for (int i = 0; i < rows.size(); i++) {
            Json.Obj row = (Json.Obj) rows.get(i);
            if ("static".equals(row.str("type"))) {
                body = row;
            }
            if ("character".equals(row.str("type"))) {
                assertEquals(30d, ((Json.Num) row.get("radius")).asDouble());
                assertEquals(128d, ((Json.Num) row.get("height")).asDouble());
            }
        }
        assertTrue(body != null);
        assertEquals(GROUP, body.lng("group"));

        Json.Obj hit = data(registry, "physics.raycast 0 200 0 0 -10 0");
        assertTrue(hit.bool("hit"));
        assertTrue(((Json.Num) hit.get("y")).asDouble() < 1d);

        world.step(1f);
        assertEquals(0, world.substeps());

        PhysicsProbe.bind(null);
        Json.Obj unbound = data(registry, "physics.stats");
        assertFalse(unbound.bool("bound"));
        assertEquals(0, unbound.lng("bodies"));
        Json.Obj noRay = data(registry, "physics.raycast");
        assertFalse(noRay.bool("bound"));
        assertFalse(noRay.bool("hit"));
        assertTrue(registry.execute("physics.stats").ok());
    }

    private Json.Obj data(CommandRegistry registry, String line) {
        CommandRegistry.Response response = registry.execute(line);
        assertTrue(response.ok(), response.json());
        return ((Json.Obj) Json.parse(response.json())).obj("data");
    }

    private Vector3 stand(float x, float z) {
        return new Vector3(x, settings.groundOffset() + settings.eyeHeight(), z);
    }

    private void floor() {
        world.addTriangles(quad(-400f, 0f, -400f, 400f, 0f, -400f, 400f, 0f, 400f, -400f, 0f, 400f), true, GROUP,
            GROUP);
    }

    private void wall(float x) {
        world.addTriangles(quad(x, 0f, -800f, x, 0f, 800f, x, 400f, 800f, x, 400f, -800f), true, GROUP, GROUP);
    }

    private void box(float x0, float x1, float height) {
        world.addTriangles(quad(x0, height, -80f, x1, height, -80f, x1, height, 80f, x0, height, 80f), true, GROUP,
            GROUP);
        world.addTriangles(quad(x0, 0f, -80f, x0, 0f, 80f, x0, height, 80f, x0, height, -80f), true, GROUP, GROUP);
    }

    private void slope(float x0, float y0, float x1, float y1, float z0, float z1) {
        int n = 8;
        for (int i = 0; i < n; i++) {
            float xa = x0 + (x1 - x0) * i / n;
            float xb = x0 + (x1 - x0) * (i + 1) / n;
            float ya = y0 + (y1 - y0) * i / n;
            float yb = y0 + (y1 - y0) * (i + 1) / n;
            world.addTriangles(quad(xa, ya, z0, xb, yb, z0, xb, yb, z1, xa, ya, z1), true, GROUP, GROUP);
        }
    }

    private static float[] quad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2,
        float z2, float x3, float y3, float z3) {
        return new float[] {
            x0, y0, z0, x1, y1, z1, x2, y2, z2,
            x0, y0, z0, x2, y2, z2, x3, y3, z3
        };
    }
}
