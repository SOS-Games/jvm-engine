package io.github.sosgames.engine.physics;

import com.badlogic.gdx.math.Matrix4;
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
 * Capsules, rigid bodies, and kinematic platforms. No window.
 */
class SimulationTest {
    private static final float DT = 1f / 60f;

    private PhysicsWorld world;

    @BeforeEach
    void open() {
        PhysicsWorld.initNatives(30f, 128f);
        world = new PhysicsWorld();
    }

    @AfterEach
    void close() {
        world.dispose();
    }

    @Test
    void capsuleCacheSharesSizesAndDropsThem() {
        CharacterSettings big = actor(128f, 30f, 96f, 4, 5, 1);
        CharacterSettings small = actor(48f, 12f, 36f, 4, 5, 1);
        CharacterMotor a = new CharacterMotor(big);
        CharacterMotor b = new CharacterMotor(big);
        CharacterMotor c = new CharacterMotor(small);
        a.bind(world);
        b.bind(world);
        assertEquals(1, world.capsuleCount());
        assertEquals(1, world.cacheHits());
        c.bind(world);
        assertEquals(2, world.capsuleCount());
        a.setSolid(true);
        c.setSolid(true);
        floor();
        Vector3 smallEye = new Vector3(120f, 1f + 36f, 0f);
        c.move(smallEye, 0f, 0f, 0f, DT);
        Vector3 bigEye = new Vector3(0f, 1f + 96f, 0f);
        a.move(bigEye, 200f, 0f, 0f, 0.5f);
        assertTrue(bigEye.x > 40f, "never reached the other actor, x=" + bigEye.x);
        assertTrue(bigEye.x < 120f - 12f - 30f + 8f, "passed through the smaller capsule, x=" + bigEye.x);
        b.bind(null);
        assertEquals(2, world.capsuleCount());
        a.bind(null);
        assertEquals(1, world.capsuleCount());
        c.bind(null);
        assertEquals(0, world.capsuleCount());
    }

    @Test
    void dynamicBoxLandsSleepsAndDoesNotTunnel() {
        world.setGravity(0f, -10f, 0f);
        world.addBox(20f, 1f, 20f, 0f, at(0f, -1f, 0f), new BodyConfig());
        int box = world.addBox(0.5f, 0.5f, 0.5f, 1f, at(0f, 4f, 0f), new BodyConfig());
        for (int i = 0; i < 400 && world.sleepingCount() == 0; i++) {
            world.step(DT);
        }
        Matrix4 pose = new Matrix4();
        assertTrue(world.readTransform(box, pose));
        assertTrue(pose.getTranslation(new Vector3()).y < 1.2f, "did not land, y=" + pose.getTranslation(new Vector3()).y);
        assertTrue(world.sleepingCount() >= 1, "box did not sleep");

        world.setGravity(0f, 0f, 0f);
        BodyConfig ccd = new BodyConfig();
        ccd.ccd = true;
        ccd.ccdRadius = 0.4f;
        ccd.ccdThreshold = 0.01f;
        int fast = world.addBox(0.4f, 0.4f, 0.4f, 1f, at(0f, 2f, 0f), ccd);
        world.addBox(0.05f, 2f, 2f, 0f, at(4f, 2f, 0f), new BodyConfig());
        world.setStep(DT, 1);
        world.setLinearVelocity(fast, 300f, 0f, 0f);
        world.step(DT);
        world.readTransform(fast, pose);
        float x = pose.getTranslation(new Vector3()).x;
        assertTrue(x < 4f, "tunneled the thin wall, x=" + x);
    }

    @Test
    void stackSettles() {
        world.setGravity(0f, -10f, 0f);
        world.addBox(4f, 0.5f, 4f, 0f, at(0f, -0.5f, 0f), new BodyConfig());
        int[] ids = new int[3];
        for (int i = 0; i < 3; i++) {
            ids[i] = world.addBox(0.5f, 0.5f, 0.5f, 1f, at(0f, 0.5f + i * 1.02f, 0f), new BodyConfig());
        }
        for (int i = 0; i < 500 && world.sleepingCount() < 3; i++) {
            world.step(DT);
        }
        assertEquals(3, world.sleepingCount());
        Matrix4 pose = new Matrix4();
        world.readTransform(ids[0], pose);
        assertTrue(pose.getTranslation(new Vector3()).y < 2f);
    }

    @Test
    void characterRidesPlatformsAndIsPushed() {
        CharacterSettings settings = actor(128f, 30f, 96f);
        CharacterMotor motor = new CharacterMotor(settings);
        motor.bind(world);
        floor();
        BodyConfig platform = new BodyConfig();
        platform.kinematic = true;
        int deck = world.addBox(80f, 0.5f, 80f, 0f, at(0f, 1f, 0f), platform);
        Vector3 eye = new Vector3(30f, 1.5f + settings.groundOffset() + settings.eyeHeight(), 0f);
        motor.move(eye, 0f, 0f, 0f, DT);
        float startY = eye.y;
        float minY = startY;
        float maxY = startY;
        Matrix4 pose = new Matrix4();
        for (int i = 1; i <= 15; i++) {
            pose.setToTranslation(i * 2f, 1f, 0f);
            world.setKinematicTarget(deck, pose, DT);
            motor.move(eye, 0f, 0f, 0f, DT);
            minY = Math.min(minY, eye.y);
            maxY = Math.max(maxY, eye.y);
            assertTrue(motor.onGround(), "left the deck");
        }
        assertTrue(Math.abs(eye.x - 60f) < 3f, "slid off, x=" + eye.x);
        assertTrue(maxY - minY < 0.5f, "jittered, dy=" + (maxY - minY));

        pose.setToTranslation(0f, 1f, 0f);
        world.setKinematicTarget(deck, pose, DT);
        motor.move(eye, 0f, 0f, 0f, DT);
        for (int i = 1; i <= 18; i++) {
            pose.setToTranslation(0f, 1f, 0f);
            pose.rotate(Vector3.Y, i * 5f);
            world.setKinematicTarget(deck, pose, DT);
            motor.move(eye, 0f, 0f, 0f, DT);
        }
        float radius = (float) Math.hypot(eye.x, eye.z);
        assertTrue(Math.abs(radius - 30f) < 6f, "left the orbit, r=" + radius + " x=" + eye.x + " z=" + eye.z);
        assertTrue(Math.abs(eye.x) < 12f, "did not swing around, x=" + eye.x);

        pose.setToTranslation(0f, 20f, 0f);
        world.setKinematicTarget(deck, pose, DT);
        motor.move(eye, 0f, 0f, 0f, DT);
        float high = eye.y;
        for (int i = 1; i <= 10; i++) {
            pose.setToTranslation(0f, 20f - i * 0.8f, 0f);
            world.setKinematicTarget(deck, pose, DT);
            motor.move(eye, 0f, 0f, 0f, DT);
            assertTrue(motor.onGround(), "lift dropped the character");
        }
        assertTrue(eye.y < high - 6f, "did not descend, y=" + eye.y + " high=" + high);

        int wall = world.addBox(8f, 80f, 80f, 0f, at(-50f, 40f, 0f), platform);
        eye.set(0f, settings.groundOffset() + settings.eyeHeight(), 0f);
        motor.move(eye, 0f, 0f, 0f, DT);
        pose.setToTranslation(0f, 40f, 0f);
        world.setKinematicTarget(wall, pose, DT);
        motor.move(eye, 0f, 0f, 0f, DT);
        assertTrue(motor.pushReport().pushed, "wall did not push");
        assertTrue(eye.x > 30f, "still inside the wall, x=" + eye.x);
        motor.bind(null);
    }

    @Test
    void sweepingWallStopsAgainstAStaticWall() {
        CharacterSettings settings = actor(128f, 30f, 96f);
        CharacterMotor motor = new CharacterMotor(settings);
        motor.bind(world);
        floor();
        world.addBox(10f, 80f, 80f, 0f, at(50f, 40f, 0f), new BodyConfig());
        BodyConfig moving = new BodyConfig();
        moving.kinematic = true;
        int wall = world.addBox(10f, 80f, 80f, 0f, at(-50f, 40f, 0f), moving);
        Vector3 eye = new Vector3(0f, settings.groundOffset() + settings.eyeHeight(), 0f);
        motor.move(eye, 0f, 0f, 0f, DT);
        world.setKinematicTarget(wall, at(20f, 40f, 0f), DT);
        motor.move(eye, 0f, 0f, 0f, DT);
        assertTrue(motor.pushReport().pushed, "wall did not push");
        assertTrue(motor.pushReport().blocked, "crush was not reported, x=" + eye.x);
        assertTrue(eye.x > 0f, "did not move, x=" + eye.x);
        assertTrue(eye.x < 12f, "embedded in the static wall, x=" + eye.x);
        motor.bind(null);
    }

    @Test
    void tinyDebrisDoesNotBlockTheWalk() {
        CharacterSettings settings = actor(128f, 30f, 96f);
        CharacterMotor motor = new CharacterMotor(settings);
        motor.bind(world);
        floor();
        world.addBox(4f, 4f, 4f, 0.2f, at(80f, 4f, 0f), new BodyConfig());
        Vector3 eye = new Vector3(0f, settings.groundOffset() + settings.eyeHeight(), 0f);
        motor.move(eye, 200f, 0f, 0f, DT);
        assertTrue(eye.x > 140f, "debris blocked the walk, x=" + eye.x);
        motor.bind(null);
    }

    @Test
    void pushMovesALightBoxOnlyWhenEnabled() {
        CharacterSettings settings = actor(128f, 30f, 96f);
        CharacterMotor motor = new CharacterMotor(settings);
        motor.bind(world);
        floor();
        int box = world.addBox(15f, 20f, 15f, 8f, at(80f, 20f, 0f), new BodyConfig());
        Vector3 eye = new Vector3(0f, settings.groundOffset() + settings.eyeHeight(), 0f);
        motor.move(eye, 40f, 0f, 0f, DT);
        world.step(DT);
        Matrix4 pose = new Matrix4();
        world.readTransform(box, pose);
        float still = pose.getTranslation(new Vector3()).x;
        assertTrue(Math.abs(still - 80f) < 1f, "moved with push off, x=" + still);

        settings.setPush(400f, 20f);
        for (int i = 0; i < 8; i++) {
            motor.move(eye, 20f, 0f, 0f, DT);
            world.step(DT);
        }
        world.readTransform(box, pose);
        float moved = pose.getTranslation(new Vector3()).x;
        assertTrue(moved > still + 1f, "push did not move the box, x=" + moved);
        motor.bind(null);
    }

    @Test
    void consoleListsDynamicsAndRayFilter() {
        int box = world.addBox(1f, 1f, 1f, 2f, at(0f, 3f, 0f), new BodyConfig());
        world.step(1f);
        assertEquals(8, world.substeps());
        CommandRegistry registry = new CommandRegistry();
        new PhysicsConsoleModule().register(registry);
        PhysicsProbe.bind(world);
        try {
            Json.Obj stats = data(registry, "physics.stats");
            assertTrue(stats.bool("bound"));
            assertEquals(1, stats.lng("dynamic"));
            assertEquals(0, stats.lng("kinematic"));
            assertTrue(stats.lng("substeps") >= 1);
            Json.Arr rows = data(registry, "physics.bodies").arr("bodies");
            Json.Obj body = (Json.Obj) rows.get(0);
            assertEquals("dynamic", body.str("type"));
            assertEquals(2d, ((Json.Num) body.get("mass")).asDouble());
            assertTrue(body.has("sleeping"));
            assertTrue(body.has("vx"));
            Json.Obj hit = data(registry, "physics.raycast 0 10 0 0 -1 0 1 -1");
            assertTrue(hit.bool("hit"));
            int shapes = world.shapeCount();
            world.removeBody(box);
            assertEquals(0, world.dynamicCount());
            assertTrue(world.shapeCount() < shapes);
        } finally {
            PhysicsProbe.bind(null);
        }
    }

    private void floor() {
        world.addTriangles(new float[] {
            -400f, 0f, -400f, 400f, 0f, -400f, 400f, 0f, 400f,
            -400f, 0f, -400f, 400f, 0f, 400f, -400f, 0f, 400f
        }, true, 1, 1);
    }

    private static Matrix4 at(float x, float y, float z) {
        return new Matrix4().setToTranslation(x, y, z);
    }

    private static CharacterSettings actor(float height, float radius, float eye) {
        return actor(height, radius, eye, 1, 1, 1);
    }

    private static CharacterSettings actor(float height, float radius, float eye, int group, int mask, int slopeMask) {
        return new CharacterSettings(height, radius, eye, 34f, 62f, 1f, 627f, 0.2f, 16f, 1f / 30f, 46f, 8192f, 512f,
            256f, group, mask, slopeMask);
    }

    private static Json.Obj data(CommandRegistry registry, String line) {
        CommandRegistry.Response response = registry.execute(line);
        assertTrue(response.ok(), response.json());
        return ((Json.Obj) Json.parse(response.json())).obj("data");
    }
}
