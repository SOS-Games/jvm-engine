package io.github.sosgames.engine.physics;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.bullet.Bullet;
import com.badlogic.gdx.physics.bullet.collision.ClosestConvexResultCallback;
import com.badlogic.gdx.physics.bullet.collision.ClosestRayResultCallback;
import com.badlogic.gdx.physics.bullet.collision.ContactResultCallback;
import com.badlogic.gdx.physics.bullet.collision.btBoxShape;
import com.badlogic.gdx.physics.bullet.collision.btBroadphaseProxy;
import com.badlogic.gdx.physics.bullet.collision.btBvhTriangleMeshShape;
import com.badlogic.gdx.physics.bullet.collision.btCapsuleShape;
import com.badlogic.gdx.physics.bullet.collision.btCollisionDispatcher;
import com.badlogic.gdx.physics.bullet.collision.btCollisionObject;
import com.badlogic.gdx.physics.bullet.collision.btCollisionObjectWrapper;
import com.badlogic.gdx.physics.bullet.collision.btCollisionShape;
import com.badlogic.gdx.physics.bullet.collision.btConvexShape;
import com.badlogic.gdx.physics.bullet.collision.btCollisionWorld;
import com.badlogic.gdx.physics.bullet.collision.btDbvtBroadphase;
import com.badlogic.gdx.physics.bullet.collision.btDefaultCollisionConfiguration;
import com.badlogic.gdx.physics.bullet.collision.btManifoldPoint;
import com.badlogic.gdx.physics.bullet.collision.btTriangleMesh;
import com.badlogic.gdx.physics.bullet.dynamics.btDiscreteDynamicsWorld;
import com.badlogic.gdx.physics.bullet.dynamics.btRigidBody;
import com.badlogic.gdx.physics.bullet.dynamics.btSequentialImpulseConstraintSolver;
import com.badlogic.gdx.physics.bullet.linearmath.btDefaultMotionState;

import io.github.sosgames.engine.core.FixedStepLoop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * A Bullet dynamics world and the queries a character reuses.
 * The game copies transforms out. Nothing here is drawn. Triangle meshes
 * from {@link #addTriangles} and boxes from {@link #addBox} are disposed
 * with the world. Objects added with {@link #addObject} stay the caller's
 * to dispose. Capsule shapes are cached per world and released when the
 * last character unbinds. Unbind characters before {@link #dispose}.
 */
public final class PhysicsWorld {
    private static final int ACTIVE_TAG = 1;
    private static final int DISABLE_DEACTIVATION = 4;

    private static boolean natives;
    private static SweepCallback sweepCb;
    private static DeepestContact contactCb;
    private static RayCallback rayCb;
    private static final Vector3 from = new Vector3();
    private static final Vector3 to = new Vector3();
    private static final Vector3 hitPoint = new Vector3();
    private static final Vector3 hitNormal = new Vector3();
    private static final Vector3 va = new Vector3();
    private static final Vector3 vb = new Vector3();
    private static final Vector3 vc = new Vector3();
    private static final Matrix4 fromMat = new Matrix4();
    private static final Matrix4 toMat = new Matrix4();
    private static final Matrix4 pose = new Matrix4();

    private final List<Tracked> tracked = new ArrayList<>();
    private final HashMap<Integer, Tracked> byId = new HashMap<>();
    private final CapsuleCache capsules = new CapsuleCache();
    private final Vector3 inertia = new Vector3();
    private final Vector3 impulse = new Vector3();
    private final Vector3 halfBox = new Vector3();
    private final Vector3 axis = new Vector3();
    private final Quaternion deltaQ = new Quaternion();
    private final Quaternion oldQ = new Quaternion();
    private btCollisionObject probe;
    private final IdentityHashMap<btCollisionObject, Tracked> byObject = new IdentityHashMap<>();
    private final List<btTriangleMesh> ownedMeshes = new ArrayList<>();
    private final List<btBvhTriangleMeshShape> ownedShapes = new ArrayList<>();
    private final List<btCollisionObject> ownedObjects = new ArrayList<>();

    private btDefaultCollisionConfiguration config;
    private btCollisionDispatcher dispatcher;
    private btDbvtBroadphase broadphase;
    private btSequentialImpulseConstraintSolver solver;
    private btDiscreteDynamicsWorld world;
    private int nextId = 1;
    private int motionEpoch;
    private int substeps;
    private long stepNanos;
    private int rayGroup = 1;
    private int rayMask = -1;
    private float fixedStep = 1f / 60f;
    private int maxSubSteps = 8;
    private FixedStepLoop loop = new FixedStepLoop(fixedStep, maxSubSteps);
    private int tickCount;
    private Tracked hidden;
    private int dynamics;
    private final ArrayList<Tracked> parked = new ArrayList<>();
    private final ArrayList<Tracked> held = new ArrayList<>();
    private final FixedStepLoop.Tick simTick = stepSeconds -> {
        if (world != null) {
            world.stepSimulation(stepSeconds, 1, stepSeconds);
        }
        tickCount++;
    };
    private boolean disposed;

    /**
     * Load the Bullet natives once. The radius and height are checked so a
     * bad call still fails. Each character owns its own capsule after that.
     */
    public static void initNatives(float radius, float height) {
        if (!(radius > 0f) || !(height > radius * 2f)) {
            throw new IllegalArgumentException("capsule");
        }
        if (natives) {
            return;
        }
        Bullet.init();
        natives = true;
        sweepCb = new SweepCallback(from, to);
        contactCb = new DeepestContact();
        rayCb = new RayCallback(from, to);
    }

    public static boolean nativesReady() {
        return natives;
    }

    public PhysicsWorld() {
        if (!natives) {
            throw new IllegalStateException("call initNatives first");
        }
        config = new btDefaultCollisionConfiguration();
        dispatcher = new btCollisionDispatcher(config);
        broadphase = new btDbvtBroadphase();
        solver = new btSequentialImpulseConstraintSolver();
        world = new btDiscreteDynamicsWorld(dispatcher, broadphase, solver, config);
        world.setGravity(new Vector3(0f, -10f, 0f));
        world.setForceUpdateAllAabbs(false);
        probe = new btCollisionObject();
        probe.setCollisionFlags(btCollisionObject.CollisionFlags.CF_NO_CONTACT_RESPONSE);
    }

    /** Fixed substep and the cap on how many run in one {@link #step}. */
    public void setStep(float fixedTimeStep, int maxSteps) {
        if (!(fixedTimeStep > 0f) || maxSteps < 1) {
            throw new IllegalArgumentException("step");
        }
        fixedStep = fixedTimeStep;
        maxSubSteps = maxSteps;
        loop = new FixedStepLoop(fixedStep, maxSubSteps);
    }

    public void setGravity(float x, float y, float z) {
        if (world != null) {
            world.setGravity(new Vector3(x, y, z));
        }
    }

    public btCollisionWorld collisionWorld() {
        return world;
    }

    public void setRayFilter(CollisionFilter filter) {
        if (filter == null) {
            throw new IllegalArgumentException("filter");
        }
        rayGroup = filter.group();
        rayMask = filter.mask();
    }

    public int rayGroup() {
        return rayGroup;
    }

    public int rayMask() {
        return rayMask;
    }

    /**
     * Advance dynamic bodies. No dynamic bodies means this does not call
     * into the solver. Transforms read afterwards are Bullet's interpolated
     * poses. {@link CharacterMotor#move} is separate and does not call this.
     *
     * @return zero. Read poses with {@link #readTransform}.
     */
    public float step(float frameSeconds) {
        long t0 = System.nanoTime();
        if (frameSeconds < 0f) {
            frameSeconds = 0f;
        }
        if (world == null || dynamics == 0) {
            note(0, System.nanoTime() - t0);
            return 0f;
        }
        tickCount = 0;
        loop.advance(frameSeconds, simTick);
        for (int i = 0; i < tracked.size(); i++) {
            Tracked row = tracked.get(i);
            if (row.body == null || row.mass <= 0f) {
                continue;
            }
            Vector3 vel = row.body.getLinearVelocity();
            row.velocity.set(vel);
            row.asleep = !row.body.isActive();
        }
        note(tickCount, System.nanoTime() - t0);
        return 0f;
    }

    public void note(int slices, long nanos) {
        substeps = slices;
        stepNanos = nanos;
    }

    public int substeps() {
        return substeps;
    }

    public double stepMs() {
        return stepNanos / 1_000_000d;
    }

    public int bodyCount() {
        return tracked.size();
    }

    public int shapeCount() {
        IdentityHashMap<btCollisionShape, Boolean> shapes = new IdentityHashMap<>();
        for (int i = 0; i < tracked.size(); i++) {
            btCollisionObject obj = tracked.get(i).obj;
            if (obj == null) {
                continue;
            }
            btCollisionShape shape = obj.getCollisionShape();
            if (shape != null) {
                shapes.put(shape, Boolean.TRUE);
            }
        }
        for (int i = 0; i < tracked.size(); i++) {
            btCollisionShape shape = tracked.get(i).ownedShape;
            if (shape != null) {
                shapes.put(shape, Boolean.TRUE);
            }
        }
        capsules.collect(shapes);
        return shapes.size();
    }

    public int cacheHits() {
        return capsules.hits();
    }

    public int capsuleCount() {
        return capsules.size();
    }

    public int dynamicCount() {
        return dynamics;
    }

    public int kinematicCount() {
        int n = 0;
        for (int i = 0; i < tracked.size(); i++) {
            if (tracked.get(i).platform) {
                n++;
            }
        }
        return n;
    }

    public int sleepingCount() {
        int n = 0;
        for (int i = 0; i < tracked.size(); i++) {
            Tracked row = tracked.get(i);
            if (row.mass > 0f && row.asleep) {
                n++;
            }
        }
        return n;
    }

    public int motionEpoch() {
        return motionEpoch;
    }

    public List<Tracked> bodies() {
        return tracked;
    }

    /** Caller disposes {@code obj} and its shape. */
    public void addObject(btCollisionObject obj, int group, int mask) {
        if (obj == null || world == null) {
            return;
        }
        world.addCollisionObject(obj, group, mask);
        track(obj, group, mask, false);
    }

    public void removeObject(btCollisionObject obj) {
        if (obj == null) {
            return;
        }
        if (world != null) {
            world.removeCollisionObject(obj);
        }
        Tracked found = byObject.remove(obj);
        if (found != null) {
            tracked.remove(found);
        }
    }

    /**
     * Static triangles in world space, nine floats each. Both windings are
     * cooked when {@code bothWindings} is set. This world disposes the mesh.
     *
     * @return the body id, or {@code -1} when there is nothing to add
     */
    public int addTriangles(float[] xyz, boolean bothWindings, int group, int mask) {
        if (world == null || xyz == null || xyz.length < 9) {
            return -1;
        }
        btTriangleMesh mesh = new btTriangleMesh();
        for (int i = 0; i + 8 < xyz.length; i += 9) {
            va.set(xyz[i], xyz[i + 1], xyz[i + 2]);
            vb.set(xyz[i + 3], xyz[i + 4], xyz[i + 5]);
            vc.set(xyz[i + 6], xyz[i + 7], xyz[i + 8]);
            mesh.addTriangle(va, vb, vc, true);
            if (bothWindings) {
                mesh.addTriangle(va, vc, vb, true);
            }
        }
        if (mesh.getNumTriangles() == 0) {
            mesh.dispose();
            return -1;
        }
        btBvhTriangleMeshShape shape = new btBvhTriangleMeshShape(mesh, true, true);
        btCollisionObject obj = new btCollisionObject();
        obj.setCollisionShape(shape);
        obj.setCollisionFlags(btCollisionObject.CollisionFlags.CF_STATIC_OBJECT);
        pose.idt();
        obj.setWorldTransform(pose);
        world.addCollisionObject(obj, group, mask);
        world.updateSingleAabb(obj);
        ownedMeshes.add(mesh);
        ownedShapes.add(shape);
        ownedObjects.add(obj);
        return track(obj, group, mask, true).id;
    }

    /** Pull one body out of the queries that must not hit it, then put it back. */
    private void hide(int id) {
        hidden = null;
        if (id == 0 || world == null) {
            return;
        }
        Tracked row = byId.get(id);
        if (row == null || row.obj == null) {
            return;
        }
        world.removeCollisionObject(row.obj);
        hidden = row;
    }

    private void show() {
        if (hidden == null || world == null || hidden.obj == null) {
            hidden = null;
            return;
        }
        world.addCollisionObject(hidden.obj, hidden.group, hidden.mask);
        world.updateSingleAabb(hidden.obj);
        hidden = null;
    }

    /** Tiny dynamic bodies are lifted out of a character query so they cannot stall a sweep. */
    private void parkDebris(float debrisMass) {
        parked.clear();
        if (debrisMass <= 0f || dynamics == 0 || world == null) {
            return;
        }
        for (int i = 0; i < tracked.size(); i++) {
            Tracked row = tracked.get(i);
            if (row == hidden || row.obj == null || !isDebris(row.id, debrisMass)) {
                continue;
            }
            world.removeCollisionObject(row.obj);
            parked.add(row);
        }
    }

    /**
     * Moved platforms are taken out of the depenetration pass. Scene motion already
     * carried or pushed the character, and a later recover must not shove them back.
     */
    public void holdMovedPlatforms() {
        held.clear();
        if (world == null) {
            return;
        }
        for (int i = 0; i < tracked.size(); i++) {
            Tracked row = tracked.get(i);
            if (!row.moved || row.obj == null || row == hidden) {
                continue;
            }
            world.removeCollisionObject(row.obj);
            held.add(row);
        }
    }

    public void releaseMovedPlatforms() {
        for (int i = 0; i < held.size(); i++) {
            Tracked row = held.get(i);
            if (row.obj != null && world != null) {
                world.addCollisionObject(row.obj, row.group, row.mask);
                world.updateSingleAabb(row.obj);
            }
        }
        held.clear();
    }

    private void unparkDebris() {
        for (int i = 0; i < parked.size(); i++) {
            Tracked row = parked.get(i);
            if (row.obj != null && world != null) {
                world.addCollisionObject(row.obj, row.group, row.mask);
                world.updateSingleAabb(row.obj);
            }
        }
        parked.clear();
    }

    public void sweepCenters(float x0, float y0, float z0, float x1, float y1, float z1, int group, int mask,
        float walkableY, btConvexShape shape, int ignoreId, float debrisMass, SweepHit best) {
        best.clear();
        if (world == null || shape == null || sweepCb == null) {
            return;
        }
        from.set(x0, y0, z0);
        to.set(x1, y1, z1);
        if (from.epsilonEquals(to, 1e-4f)) {
            return;
        }
        fromMat.setToTranslation(from);
        toMat.setToTranslation(to);
        sweepCb.prepare(this, ignoreId, debrisMass);
        sweepCb.setRayFromWorld(from);
        sweepCb.setConvexToWorld(to);
        sweepCb.setClosestHitFraction(1f);
        sweepCb.setHitCollisionObject(null);
        sweepCb.setCollisionFilterGroup(group);
        sweepCb.setCollisionFilterMask(mask);
        hide(ignoreId);
        parkDebris(debrisMass);
        try {
            world.convexSweepTest(shape, fromMat, toMat, sweepCb);
        } finally {
            unparkDebris();
            show();
        }
        if (!sweepCb.hasHit()) {
            return;
        }
        sweepCb.getHitPointWorld(hitPoint);
        sweepCb.getHitNormalWorld(hitNormal);
        best.ok = true;
        best.fraction = sweepCb.getClosestHitFraction();
        best.y = hitPoint.y;
        best.nx = hitNormal.x;
        best.ny = hitNormal.y;
        best.nz = hitNormal.z;
        best.walkable = hitNormal.y > walkableY;
        btCollisionObject hitObj = sweepCb.getHitCollisionObject();
        best.hitId = hitObj == null ? 0 : hitObj.getUserIndex();
    }

    public boolean deepest(float x, float y, float z, int group, int mask, float walkableY, btCollisionShape shape,
        int ignoreId, float debrisMass, SweepHit best) {
        best.clear();
        if (world == null || probe == null || shape == null) {
            return false;
        }
        probe.setCollisionShape(shape);
        fromMat.setToTranslation(x, y, z);
        probe.setWorldTransform(fromMat);
        contactCb.prepare(walkableY, ignoreId);
        contactCb.setCollisionFilterGroup(group);
        contactCb.setCollisionFilterMask(mask);
        hide(ignoreId);
        parkDebris(debrisMass);
        try {
            world.contactTest(probe, contactCb);
        } finally {
            unparkDebris();
            show();
        }
        if (!contactCb.ok) {
            return false;
        }
        best.ok = true;
        best.depth = contactCb.depth;
        best.y = contactCb.y;
        best.nx = contactCb.nx;
        best.ny = contactCb.ny;
        best.nz = contactCb.nz;
        best.walkable = contactCb.walkable;
        best.hitId = contactCb.hitId;
        return true;
    }

    /** True when the capsule at this center overlaps that one object. */
    public boolean contactPair(btCollisionObject obj, float x, float y, float z, int group, int mask,
        float walkableY, btCollisionShape shape) {
        return contactPair(obj, x, y, z, group, mask, walkableY, shape, null);
    }

    /** Same test, and the deepest contact is written into {@code best} when it hits. */
    public boolean contactPair(btCollisionObject obj, float x, float y, float z, int group, int mask,
        float walkableY, btCollisionShape shape, SweepHit best) {
        if (best != null) {
            best.clear();
        }
        if (world == null || probe == null || obj == null || shape == null) {
            return false;
        }
        probe.setCollisionShape(shape);
        fromMat.setToTranslation(x, y, z);
        probe.setWorldTransform(fromMat);
        contactCb.prepare(walkableY, 0);
        contactCb.setCollisionFilterGroup(group);
        contactCb.setCollisionFilterMask(mask);
        world.contactPairTest(probe, obj, contactCb);
        if (!contactCb.ok || best == null) {
            return contactCb.ok;
        }
        best.ok = true;
        best.depth = contactCb.depth;
        best.y = contactCb.y;
        best.nx = contactCb.nx;
        best.ny = contactCb.ny;
        best.nz = contactCb.nz;
        best.walkable = contactCb.walkable;
        best.hitId = contactCb.hitId;
        return true;
    }

    /** Downward ray. {@link Float#NaN} when nothing is hit. */
    public float rayDown(float x, float y, float z, float length, int group, int mask) {
        return rayDown(x, y, z, length, group, mask, 0, 0f);
    }

    public float rayDown(float x, float y, float z, float length, int group, int mask, int ignoreId, float debrisMass) {
        if (!ray(x, y, z, x, y - length, z, group, mask, ignoreId, debrisMass, hitPoint, hitNormal)) {
            return Float.NaN;
        }
        return hitPoint.y;
    }

    public boolean ray(float x0, float y0, float z0, float x1, float y1, float z1, int group, int mask,
        Vector3 pointOut, Vector3 normalOut) {
        return ray(x0, y0, z0, x1, y1, z1, group, mask, 0, 0f, pointOut, normalOut);
    }

    public boolean ray(float x0, float y0, float z0, float x1, float y1, float z1, int group, int mask, int ignoreId,
        float debrisMass, Vector3 pointOut, Vector3 normalOut) {
        if (world == null || rayCb == null) {
            return false;
        }
        from.set(x0, y0, z0);
        to.set(x1, y1, z1);
        rayCb.prepare(this, ignoreId, debrisMass);
        rayCb.setCollisionObject(null);
        rayCb.setClosestHitFraction(1f);
        rayCb.setRayFromWorld(from);
        rayCb.setRayToWorld(to);
        rayCb.setCollisionFilterGroup(group);
        rayCb.setCollisionFilterMask(mask);
        hide(ignoreId);
        parkDebris(debrisMass);
        try {
            world.rayTest(from, to, rayCb);
        } finally {
            unparkDebris();
            show();
        }
        if (!rayCb.hasHit()) {
            return false;
        }
        if (pointOut != null) {
            rayCb.getHitPointWorld(pointOut);
        }
        if (normalOut != null) {
            rayCb.getHitNormalWorld(normalOut);
        }
        return true;
    }

    public float rayFraction() {
        return rayCb == null ? 1f : rayCb.getClosestHitFraction();
    }

    /** True when a triangle sits strictly between the two points. */
    public boolean blocked(float x0, float y0, float z0, float x1, float y1, float z1, int group, int mask) {
        return blocked(x0, y0, z0, x1, y1, z1, group, mask, 0, 0f);
    }

    public boolean blocked(float x0, float y0, float z0, float x1, float y1, float z1, int group, int mask,
        int ignoreId, float debrisMass) {
        if (world == null || tracked.isEmpty() || rayCb == null) {
            return false;
        }
        if (!ray(x0, y0, z0, x1, y1, z1, group, mask, ignoreId, debrisMass, null, null)) {
            return false;
        }
        return rayCb.getClosestHitFraction() < 0.97f;
    }

    public btCapsuleShape acquireCapsule(float radius, float height) {
        return capsules.acquire(radius, height);
    }

    public void releaseCapsule(btCapsuleShape shape) {
        capsules.release(shape);
    }

    /** A character row for the console. The capsule stays out of the world until {@link #enableSolid}. */
    public void attachCharacter(CharacterMotor motor) {
        if (motor == null || world == null) {
            return;
        }
        Tracked row = new Tracked(nextId++, null, motor.settings().group(), motor.settings().mask(), false);
        row.character = true;
        row.motor = motor;
        row.radius = motor.settings().radius();
        row.height = motor.settings().height();
        tracked.add(row);
        byId.put(row.id, row);
        motor.attached(row.id);
    }

    public void detachCharacter(int id) {
        Tracked row = byId.get(id);
        if (row == null) {
            return;
        }
        disableSolid(id);
        tracked.remove(row);
        byId.remove(id);
    }

    public void enableSolid(int id, btCapsuleShape shape) {
        Tracked row = byId.get(id);
        if (row == null || shape == null || row.obj != null || world == null) {
            return;
        }
        btCollisionObject obj = new btCollisionObject();
        obj.setCollisionShape(shape);
        obj.setCollisionFlags(btCollisionObject.CollisionFlags.CF_KINEMATIC_OBJECT);
        obj.setActivationState(DISABLE_DEACTIVATION);
        obj.setUserIndex(id);
        pose.idt();
        obj.setWorldTransform(pose);
        world.addCollisionObject(obj, row.group, row.mask);
        world.updateSingleAabb(obj);
        row.obj = obj;
        row.solidOwned = true;
        byObject.put(obj, row);
    }

    public void disableSolid(int id) {
        Tracked row = byId.get(id);
        if (row == null || row.obj == null || !row.solidOwned) {
            return;
        }
        if (world != null) {
            world.removeCollisionObject(row.obj);
        }
        byObject.remove(row.obj);
        row.obj.dispose();
        row.obj = null;
        row.solidOwned = false;
    }

    public void syncSolid(int id, float x, float y, float z) {
        Tracked row = byId.get(id);
        if (row == null || row.obj == null || world == null) {
            return;
        }
        pose.setToTranslation(x, y, z);
        row.obj.setWorldTransform(pose);
        world.updateSingleAabb(row.obj);
    }

    /**
     * Box in world space. Half extents are the distance from the center to a face.
     * Mass zero and {@link BodyConfig#kinematic} make a moving platform.
     * This world disposes the shape.
     */
    public int addBox(float hx, float hy, float hz, float mass, Matrix4 transform, BodyConfig config) {
        if (world == null || transform == null) {
            return -1;
        }
        halfBox.set(Math.max(hx, 0.01f), Math.max(hy, 0.01f), Math.max(hz, 0.01f));
        btBoxShape shape = new btBoxShape(new Vector3(halfBox));
        return addBody(shape, true, mass, transform, config == null ? new BodyConfig() : config);
    }

    public void setKinematicTarget(int id, Matrix4 target, float dt) {
        Tracked row = byId.get(id);
        if (row == null || !row.platform || target == null || row.obj == null || world == null) {
            return;
        }
        row.previous.set(row.current);
        row.current.set(target);
        row.obj.setWorldTransform(row.current);
        world.updateSingleAabb(row.obj);
        row.current.getTranslation(impulse);
        row.previous.getTranslation(inertia);
        row.velocity.set(impulse).sub(inertia);
        if (row.body != null) {
            if (dt > 1e-5f) {
                impulse.set(row.velocity).scl(1f / dt);
            } else {
                impulse.setZero();
            }
            row.body.setLinearVelocity(impulse);
            row.previous.getRotation(oldQ);
            row.current.getRotation(deltaQ);
            oldQ.conjugate();
            deltaQ.mul(oldQ);
            float angle = deltaQ.getAxisAngleRad(axis);
            if (dt > 1e-5f && angle > 1e-5f) {
                axis.scl(angle / dt);
            } else {
                axis.setZero();
            }
            row.body.setAngularVelocity(axis);
        }
        row.moved = true;
        motionEpoch++;
    }

    public boolean copyPlatform(int id, Matrix4 previous, Matrix4 current) {
        Tracked row = byId.get(id);
        if (row == null || !row.platform || !row.moved || previous == null || current == null) {
            return false;
        }
        previous.set(row.previous);
        current.set(row.current);
        return true;
    }

    public int platformCount() {
        return kinematicCount();
    }

    public int platformId(int index) {
        int seen = 0;
        for (int i = 0; i < tracked.size(); i++) {
            Tracked row = tracked.get(i);
            if (!row.platform) {
                continue;
            }
            if (seen == index) {
                return row.id;
            }
            seen++;
        }
        return 0;
    }

    public boolean platformMoved(int id) {
        Tracked row = byId.get(id);
        return row != null && row.moved;
    }

    public btCollisionObject object(int id) {
        Tracked row = byId.get(id);
        return row == null ? null : row.obj;
    }

    public void pushDynamic(int id, float vx, float vy, float vz, float push, float maxMass) {
        if (push <= 0f) {
            return;
        }
        Tracked row = byId.get(id);
        if (row == null || row.body == null || row.mass <= 0f || row.mass > maxMass || row.platform) {
            return;
        }
        float len = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (len < 1e-4f) {
            return;
        }
        impulse.set(vx / len, vy / len, vz / len).scl(push);
        row.body.activate(true);
        row.body.applyCentralImpulse(impulse);
    }

    public void setLinearVelocity(int id, float x, float y, float z) {
        Tracked row = byId.get(id);
        if (row == null || row.body == null) {
            return;
        }
        impulse.set(x, y, z);
        row.body.setLinearVelocity(impulse);
        row.velocity.set(impulse);
        row.body.activate(true);
        row.asleep = false;
    }

    /** Interpolated pose. The matrix is the caller's. */
    public boolean readTransform(int id, Matrix4 out) {
        Tracked row = byId.get(id);
        if (row == null || row.obj == null || out == null) {
            return false;
        }
        row.obj.getWorldTransform(out);
        return true;
    }

    public void removeBody(int id) {
        Tracked row = byId.get(id);
        if (row == null || row.character) {
            return;
        }
        btCollisionObject obj = row.obj;
        disposeRigid(row);
        tracked.remove(row);
        byId.remove(id);
        if (obj != null) {
            byObject.remove(obj);
        }
    }

    boolean isDebris(int id, float debrisMass) {
        if (debrisMass <= 0f || id == 0) {
            return false;
        }
        Tracked row = byId.get(id);
        return row != null && row.mass > 0f && !row.platform && row.mass <= debrisMass;
    }

    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        for (int i = tracked.size() - 1; i >= 0; i--) {
            Tracked row = tracked.get(i);
            if (row.character) {
                disableSolid(row.id);
            } else if (row.body != null || row.ownShape) {
                disposeRigid(row);
                if (row.obj != null) {
                    byObject.remove(row.obj);
                }
            }
        }
        for (int i = 0; i < ownedObjects.size(); i++) {
            btCollisionObject obj = ownedObjects.get(i);
            if (world != null) {
                world.removeCollisionObject(obj);
            }
            obj.dispose();
        }
        for (int i = 0; i < ownedShapes.size(); i++) {
            ownedShapes.get(i).dispose();
        }
        for (int i = 0; i < ownedMeshes.size(); i++) {
            ownedMeshes.get(i).dispose();
        }
        ownedObjects.clear();
        ownedShapes.clear();
        ownedMeshes.clear();
        tracked.clear();
        byObject.clear();
        byId.clear();
        capsules.dispose();
        if (probe != null) {
            probe.dispose();
            probe = null;
        }
        if (world != null) {
            world.dispose();
            world = null;
        }
        if (solver != null) {
            solver.dispose();
            solver = null;
        }
        if (dispatcher != null) {
            dispatcher.dispose();
            dispatcher = null;
        }
        if (broadphase != null) {
            broadphase.dispose();
            broadphase = null;
        }
        if (config != null) {
            config.dispose();
            config = null;
        }
    }

    /** Viewer shutdown. Capsules belong to each world, not this process. */
    public static void releaseNatives() {
        if (sweepCb != null) {
            sweepCb.dispose();
            sweepCb = null;
        }
        if (contactCb != null) {
            contactCb.dispose();
            contactCb = null;
        }
        if (rayCb != null) {
            rayCb.dispose();
            rayCb = null;
        }
        natives = false;
    }

    private int addBody(btCollisionShape shape, boolean ownShape, float mass, Matrix4 transform, BodyConfig config) {
        inertia.setZero();
        float usedMass = config.kinematic ? 0f : Math.max(0f, mass);
        if (usedMass > 0f) {
            shape.calculateLocalInertia(usedMass, inertia);
        }
        btDefaultMotionState motion = new btDefaultMotionState(transform);
        btRigidBody body = new btRigidBody(usedMass, motion, shape, inertia);
        body.setFriction(config.friction);
        body.setRestitution(config.restitution);
        body.setDamping(config.linearDamping, config.angularDamping);
        body.setSleepingThresholds(Math.max(0f, config.linearSleep), Math.max(0f, config.angularSleep));
        if (config.ccd) {
            body.setCcdSweptSphereRadius(Math.max(0f, config.ccdRadius));
            body.setCcdMotionThreshold(Math.max(0f, config.ccdThreshold));
        }
        if (config.kinematic) {
            body.setCollisionFlags(body.getCollisionFlags() | btCollisionObject.CollisionFlags.CF_KINEMATIC_OBJECT);
            body.setActivationState(DISABLE_DEACTIVATION);
        } else if (usedMass > 0f) {
            body.setActivationState(ACTIVE_TAG);
            body.activate(true);
        }
        body.setWorldTransform(transform);
        world.addRigidBody(body, config.group, config.mask);
        world.updateSingleAabb(body);
        Tracked row = track(body, config.group, config.mask, true);
        row.body = body;
        row.motion = motion;
        row.ownShape = ownShape;
        row.ownedShape = ownShape ? shape : null;
        row.mass = usedMass;
        row.platform = config.kinematic;
        if (usedMass > 0f && !config.kinematic) {
            dynamics++;
        }
        if (config.kinematic) {
            row.previous = new Matrix4(transform);
            row.current = new Matrix4(transform);
        }
        body.setUserIndex(row.id);
        return row.id;
    }

    private void disposeRigid(Tracked row) {
        if (row.obj != null && world != null) {
            world.removeCollisionObject(row.obj);
        }
        if (row.body != null) {
            row.body.dispose();
            row.body = null;
            row.obj = null;
        } else if (row.obj != null) {
            row.obj.dispose();
            row.obj = null;
        }
        if (row.motion != null) {
            row.motion.dispose();
            row.motion = null;
        }
        if (row.ownShape && row.ownedShape != null) {
            row.ownedShape.dispose();
            row.ownedShape = null;
            row.ownShape = false;
        }
        if (row.mass > 0f && !row.platform) {
            dynamics = Math.max(0, dynamics - 1);
            row.mass = 0f;
        }
    }

    private Tracked track(btCollisionObject obj, int group, int mask, boolean owned) {
        Tracked row = new Tracked(nextId++, obj, group, mask, owned);
        if (obj != null) {
            obj.setUserIndex(row.id);
            byObject.put(obj, row);
        }
        tracked.add(row);
        byId.put(row.id, row);
        return row;
    }

    /** One body the console can list. */
    public static final class Tracked {
        final int id;
        btCollisionObject obj;
        final int group;
        final int mask;
        final boolean owned;
        btRigidBody body;
        btDefaultMotionState motion;
        btCollisionShape ownedShape;
        boolean ownShape;
        boolean character;
        boolean platform;
        boolean solidOwned;
        boolean moved;
        boolean asleep;
        float mass;
        float radius;
        float height;
        CharacterMotor motor;
        Matrix4 previous;
        Matrix4 current;
        final Vector3 velocity = new Vector3();

        Tracked(int id, btCollisionObject obj, int group, int mask, boolean owned) {
            this.id = id;
            this.obj = obj;
            this.group = group;
            this.mask = mask;
            this.owned = owned;
        }

        public int id() {
            return id;
        }

        public int group() {
            return group;
        }

        public int mask() {
            return mask;
        }

        public float mass() {
            return mass;
        }

        public boolean sleeping() {
            return asleep;
        }

        public float radius() {
            return radius;
        }

        public float height() {
            return height;
        }

        public String type() {
            if (character) {
                return "character";
            }
            if (platform) {
                return "kinematic";
            }
            if (mass > 0f) {
                return "dynamic";
            }
            if (obj == null) {
                return "static";
            }
            int flags = obj.getCollisionFlags();
            if ((flags & btCollisionObject.CollisionFlags.CF_KINEMATIC_OBJECT) != 0) {
                return "kinematic";
            }
            if ((flags & btCollisionObject.CollisionFlags.CF_STATIC_OBJECT) != 0) {
                return "static";
            }
            return "dynamic";
        }

        public void translation(Vector3 out) {
            if (character && motor != null) {
                motor.copyCenter(out);
                return;
            }
            if (obj == null) {
                out.setZero();
                return;
            }
            obj.getWorldTransform(pose);
            pose.getTranslation(out);
        }

        public void velocity(Vector3 out) {
            if (character && motor != null) {
                motor.copyVelocity(out);
                return;
            }
            out.set(velocity);
        }
    }

    private static final class DeepestContact extends ContactResultCallback {
        boolean ok;
        float depth;
        float y;
        float nx;
        float ny = 1f;
        float nz;
        boolean walkable;
        int hitId;
        private float walkableY = 0.7f;
        private int ignoreId;
        private final Vector3 normal = new Vector3();
        private final Vector3 point = new Vector3();

        void prepare(float walkableY, int ignoreId) {
            this.walkableY = walkableY;
            this.ignoreId = ignoreId;
            ok = false;
            depth = 0f;
            y = 0f;
            nx = 0f;
            ny = 1f;
            nz = 0f;
            walkable = false;
            hitId = 0;
        }

        @Override
        public float addSingleResult(btManifoldPoint cp, btCollisionObjectWrapper colObj0Wrap, int partId0, int index0,
            btCollisionObjectWrapper colObj1Wrap, int partId1, int index1) {
            if (ignoreId != 0 && (indexed(colObj0Wrap) == ignoreId || indexed(colObj1Wrap) == ignoreId)) {
                return 1f;
            }
            float dist = cp.getDistance();
            if (dist >= 0f) {
                return 1f;
            }
            float d = -dist;
            if (ok && d <= depth) {
                return 1f;
            }
            cp.getNormalWorldOnB(normal);
            cp.getPositionWorldOnB(point);
            ok = true;
            depth = d;
            y = point.y;
            nx = normal.x;
            ny = normal.y;
            nz = normal.z;
            walkable = normal.y > walkableY;
            btCollisionObject other = colObj1Wrap == null ? null : colObj1Wrap.getCollisionObject();
            hitId = other == null ? 0 : other.getUserIndex();
            return d;
        }

        private static int indexed(btCollisionObjectWrapper wrap) {
            if (wrap == null) {
                return 0;
            }
            btCollisionObject obj = wrap.getCollisionObject();
            return obj == null ? 0 : obj.getUserIndex();
        }
    }

    private static final class SweepCallback extends ClosestConvexResultCallback {
        private PhysicsWorld host;
        private int ignoreId;
        private float debrisMass;

        SweepCallback(Vector3 from, Vector3 to) {
            super(from, to);
        }

        void prepare(PhysicsWorld host, int ignoreId, float debrisMass) {
            this.host = host;
            this.ignoreId = ignoreId;
            this.debrisMass = debrisMass;
        }

        @Override
        public boolean needsCollision(btBroadphaseProxy proxy) {
            if (!super.needsCollision(proxy)) {
                return false;
            }
            return allow(proxy);
        }

        private boolean allow(btBroadphaseProxy proxy) {
            if (proxy == null || host == null) {
                return true;
            }
            btCollisionObject obj = btCollisionObject.getInstance(proxy.getClientObject());
            if (obj == null) {
                return true;
            }
            int id = obj.getUserIndex();
            if (ignoreId != 0 && id == ignoreId) {
                return false;
            }
            return !host.isDebris(id, debrisMass);
        }
    }

    private static final class RayCallback extends ClosestRayResultCallback {
        private PhysicsWorld host;
        private int ignoreId;
        private float debrisMass;

        RayCallback(Vector3 from, Vector3 to) {
            super(from, to);
        }

        void prepare(PhysicsWorld host, int ignoreId, float debrisMass) {
            this.host = host;
            this.ignoreId = ignoreId;
            this.debrisMass = debrisMass;
        }

        @Override
        public boolean needsCollision(btBroadphaseProxy proxy) {
            if (!super.needsCollision(proxy)) {
                return false;
            }
            if (proxy == null || host == null) {
                return true;
            }
            btCollisionObject obj = btCollisionObject.getInstance(proxy.getClientObject());
            if (obj == null) {
                return true;
            }
            int id = obj.getUserIndex();
            if (ignoreId != 0 && id == ignoreId) {
                return false;
            }
            return !host.isDebris(id, debrisMass);
        }
    }
}
