package io.github.sosgames.engine.physics;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.bullet.collision.btCapsuleShape;
import com.badlogic.gdx.physics.bullet.collision.btCollisionObject;

/**
 * Kinematic capsule move: sweep, slide along a corner or a walkable slope,
 * step up, snap to the ground, and push back out of a wall. The capsule is
 * not a rigid body. Standing on a kinematic platform carries this pose with
 * it. A platform that sweeps into the capsule pushes it out and reports a
 * crush instead of tunneling. Push impulse defaults off.
 * Limits come from {@link CharacterSettings}. Scratch vectors are reused.
 */
public final class CharacterMotor {
    private final CharacterSettings settings;
    private final SweepHit best = new SweepHit();
    private final float[] slid = new float[3];
    private final PushReport pushReport = new PushReport();
    private final Matrix4 ridePrev = new Matrix4();
    private final Matrix4 rideCur = new Matrix4();
    private final Quaternion rideOld = new Quaternion();
    private final Quaternion rideNew = new Quaternion();
    private final Vector3 rideOffset = new Vector3();
    private final Vector3 pushDir = new Vector3();
    private PhysicsWorld world;
    private btCapsuleShape capsule;
    private btCapsuleShape fitted;
    private float fittedHeight;
    private int trackId;
    private int solidId;
    private boolean solidWanted;
    private int groundId;
    private int rodeEpoch = -1;
    private boolean hasPose;
    private float poseX;
    private float poseY;
    private float poseZ;
    private float lastVx;
    private float lastVy;
    private float lastVz;
    private float vy;
    // Latched while the caller drives vertical motion upward (dy > 0:
    // a jump). Suppresses the step-down floor snap on the way back
    // down: a jump apex can sit inside step-down tolerance of the
    // floor, and snapping there teleports the character to the ground
    // the frame the caller stops adding upward motion. Cleared on
    // landing (either snap path); inert while gravity is off.
    private boolean dyAirborne;

    public CharacterMotor(CharacterSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("settings");
        }
        this.settings = settings;
    }

    public void bind(PhysicsWorld world) {
        if (this.world == world) {
            return;
        }
        detach();
        this.world = world;
        if (world == null) {
            return;
        }
        capsule = world.acquireCapsule(settings.radius(), settings.height());
        world.attachCharacter(this);
        if (solidWanted) {
            world.enableSolid(trackId, capsule);
            solidId = trackId;
        }
    }

    /** When set, other sweeps can hit this capsule. The player stays off. */
    public void setSolid(boolean solid) {
        solidWanted = solid;
        if (world == null || capsule == null) {
            return;
        }
        if (solid && solidId == 0) {
            world.enableSolid(trackId, capsule);
            solidId = trackId;
        } else if (!solid && solidId != 0) {
            world.disableSolid(solidId);
            solidId = 0;
        }
    }

    public PushReport pushReport() {
        return pushReport;
    }

    public btCapsuleShape capsule() {
        return capsule;
    }

    void attached(int id) {
        trackId = id;
    }

    int trackId() {
        return trackId;
    }

    void copyCenter(Vector3 out) {
        out.set(poseX, poseY + settings.halfHeight(), poseZ);
    }

    void copyVelocity(Vector3 out) {
        out.set(lastVx, lastVy, lastVz);
    }

    /** Horizontal velocity of the last move, world units per second. */
    public float lastVx() {
        return lastVx;
    }

    public float lastVz() {
        return lastVz;
    }

    private void detach() {
        if (world == null) {
            capsule = null;
            solidId = 0;
            trackId = 0;
            return;
        }
        if (solidId != 0) {
            world.disableSolid(solidId);
            solidId = 0;
        }
        if (trackId != 0) {
            world.detachCharacter(trackId);
            trackId = 0;
        }
        releaseFitted();
        if (capsule != null) {
            world.releaseCapsule(capsule);
            capsule = null;
        }
        world = null;
        groundId = 0;
        lastBlock = "";
        blockReason = "";
    }

    public CharacterSettings settings() {
        return settings;
    }

    public SweepHit hit() {
        return best;
    }

    public void setVertical(float velocity) {
        vy = velocity;
    }

    public boolean onGround() {
        return onGround;
    }

    /** Physics id of the body the last ground refresh stood on (0 = terrain/none). */
    public int groundId() {
        return groundId;
    }

    public float floorY() {
        return floorY;
    }

    public float ceilY() {
        return ceilY;
    }

    private boolean onGround;
    private float floorY = Float.NaN;
    private float ceilY = Float.NaN;
    /** Why a recent move stopped short, for debug dumps. Empty when nothing blocked it lately. */
    private String blockReason = "";
    /** Last block reason ever marked since bind, even after the recent window passes. */
    private String lastBlock = "";
    private int moveCount;
    private int blockStamp = Integer.MIN_VALUE / 2;

    public String blockReason() {
        return moveCount - blockStamp < 120 && !blockReason.isEmpty() ? blockReason : "";
    }

    /** Sticky reason for the last blocked move. Empty when nothing has blocked it since bind. */
    public String lastBlockReason() {
        return lastBlock;
    }

    private void markBlock(String reason) {
        blockReason = reason;
        lastBlock = reason;
        blockStamp = moveCount;
    }

    /**
     * Move the eye point. {@code dx/dy/dz} are world units for this frame,
     * not a velocity. A long frame is split so a thin wall cannot be crossed.
     */
    public void move(Vector3 eye, float dx, float dy, float dz, float dt) {
        if (eye == null || world == null) {
            vy = 0f;
            return;
        }
        long t0 = System.nanoTime();
        moveCount++;
        int slices = 0;
        if (dt < 0f) {
            dt = 0f;
        }
        float x = eye.x;
        float z = eye.z;
        float feet = eye.y - settings.eyeHeight();
        if (!hasPose) {
            poseX = x;
            poseY = feet;
            poseZ = z;
            hasPose = true;
        }
        world.holdMovedPlatforms();
        try {
            recover(x, feet, z);
        } finally {
            world.releaseMovedPlatforms();
        }
        x = best.px;
        feet = best.py;
        z = best.pz;
        applySceneMotion(x, feet, z);
        x = slid[0];
        feet = slid[1];
        z = slid[2];
        float len = len3(dx, dy, dz);
        int parts = Math.max(1, (int) Math.ceil(len / settings.slice()));
        int timeParts = Math.max(1, (int) Math.ceil(dt / settings.maxSliceSeconds()));
        parts = Math.max(parts, timeParts);
        float inv = 1f / parts;
        for (int i = 0; i < parts; i++) {
            collide(x, feet, z, dx * inv, dy * inv, dz * inv);
            slices++;
            x = slid[0];
            feet = slid[1];
            z = slid[2];
        }
        if (dy > 0f) {
            dyAirborne = true;
        }
        sweepDown(x, feet + 2f, z, settings.stepDown() + 4f);
        boolean floorHere = best.ok && best.walkable && best.y <= feet + 2f
            && feet - best.y <= settings.stepDown();
        if (floorHere && dy <= 0f && !(dyAirborne && settings.gravityScale() > 0f)) {
            feet = best.y + settings.groundOffset();
            onGround = true;
            vy = 0f;
            dyAirborne = false;
        } else {
            onGround = false;
            if (dy <= 0f && settings.gravityScale() > 0f) {
                int gParts = Math.max(1, (int) Math.ceil(dt / settings.maxSliceSeconds()));
                float gdt = dt / gParts;
                for (int i = 0; i < gParts; i++) {
                    vy -= settings.gravity() * gdt;
                    if (vy > 0f) {
                        vy = 0f;
                    }
                    float fall = vy * gdt;
                    int fallParts = Math.max(1, (int) Math.ceil(Math.abs(fall) / settings.slice()));
                    float slice = fall / fallParts;
                    for (int s = 0; s < fallParts; s++) {
                        collide(x, feet, z, 0f, slice, 0f);
                        slices++;
                        x = slid[0];
                        feet = slid[1];
                        z = slid[2];
                    }
                    sweepDown(x, feet + 2f, z, settings.stepDown() + 4f);
                    if (best.ok && best.walkable && feet - best.y <= settings.groundOffset() + 4f) {
                        feet = best.y + settings.groundOffset();
                        onGround = true;
                        vy = 0f;
                        dyAirborne = false;
                        break;
                    }
                }
            } else {
                vy = 0f;
            }
        }
        sweepUp(x, feet, z, Math.max(settings.stepUp() + 8f, dy));
        // A ramp or stair through the torso is above the feet and below the eyes.
        // Only a hit above the eyes is a ceiling.
        if (best.ok && best.y > feet + settings.eyeHeight()
            && feet + settings.height() > best.y - settings.margin()) {
            feet = best.y - settings.height() - settings.margin();
            if (vy > 0f) {
                vy = 0f;
            }
        }
        world.holdMovedPlatforms();
        try {
            recover(x, feet, z);
        } finally {
            world.releaseMovedPlatforms();
        }
        x = best.px;
        feet = best.py;
        z = best.pz;
        eye.set(x, feet + settings.eyeHeight(), z);
        float invDt = dt > 1e-5f ? 1f / dt : 0f;
        lastVx = (x - poseX) * invDt;
        lastVy = (feet - poseY) * invDt;
        lastVz = (z - poseZ) * invDt;
        poseX = x;
        poseY = feet;
        poseZ = z;
        if (solidId != 0) {
            world.syncSolid(solidId, x, feet + settings.halfHeight(), z);
        }
        pushReport.x = eye.x;
        pushReport.y = eye.y;
        pushReport.z = eye.z;
        refresh(x, feet, z);
        releaseFitted();
        world.note(slices, System.nanoTime() - t0);
    }

    private void applySceneMotion(float x, float feet, float z) {
        pushReport.clear();
        setSlid(x, feet, z);
        if (world == null) {
            return;
        }
        int epoch = world.motionEpoch();
        if (epoch == rodeEpoch) {
            return;
        }
        rodeEpoch = epoch;
        if (world.copyPlatform(groundId, ridePrev, rideCur)) {
            ridePrev.getTranslation(rideOffset);
            float ox = x - rideOffset.x;
            float oy = feet - rideOffset.y;
            float oz = z - rideOffset.z;
            ridePrev.getRotation(rideOld);
            rideCur.getRotation(rideNew);
            rideOld.conjugate();
            rideNew.mul(rideOld);
            rideOffset.set(ox, oy, oz);
            rideNew.transform(rideOffset);
            rideCur.getTranslation(pushDir);
            setSlid(pushDir.x + rideOffset.x, pushDir.y + rideOffset.y, pushDir.z + rideOffset.z);
        }
        int platforms = world.platformCount();
        for (int i = 0; i < platforms; i++) {
            int id = world.platformId(i);
            if (id == 0 || id == groundId || !world.platformMoved(id)) {
                continue;
            }
            separateFrom(id);
        }
    }

    private void separateFrom(int id) {
        btCollisionObject obj = world.object(id);
        if (obj == null || capsule == null || !world.copyPlatform(id, ridePrev, rideCur)) {
            return;
        }
        ridePrev.getTranslation(rideOffset);
        rideCur.getTranslation(pushDir);
        pushDir.sub(rideOffset);
        float motion = pushDir.len();
        float cx = slid[0];
        float cy = slid[1] + settings.halfHeight();
        float cz = slid[2];
        if (!world.contactPair(obj, cx, cy, cz, settings.group(), settings.mask(), settings.maxSlopeCos(), capsule,
            best)) {
            return;
        }
        float depth = best.depth;
        if (motion > 1e-4f) {
            pushDir.scl(1f / motion);
        } else {
            pushDir.set(best.nx, best.ny, best.nz);
            if (pushDir.len2() < 1e-8f) {
                return;
            }
            pushDir.nor();
        }
        float push = depth + settings.margin();
        float destX = slid[0] + pushDir.x * push;
        float destY = slid[1] + pushDir.y * push;
        float destZ = slid[2] + pushDir.z * push;
        float half = settings.halfHeight();
        world.sweepCenters(slid[0], slid[1] + half, slid[2], destX, destY + half, destZ, settings.group(),
            settings.mask(), settings.maxSlopeCos(), capsule, id, settings.debrisMass(), best);
        pushReport.pushed = true;
        if (!best.ok) {
            setSlid(destX, destY, destZ);
            return;
        }
        float travel = Math.max(0f, best.fraction * push - settings.margin());
        float scale = push > 1e-4f ? travel / push : 0f;
        setSlid(slid[0] + pushDir.x * push * scale, slid[1] + pushDir.y * push * scale,
            slid[2] + pushDir.z * push * scale);
        if (best.fraction < 0.99f) {
            pushReport.blocked = true;
        }
    }

    public void sweepDown(float x, float fromFeet, float z, float maxDist) {
        sweepPose(x, fromFeet, z, x, fromFeet - maxDist, z);
    }

    public void sweepUp(float x, float feet, float z, float maxDist) {
        sweepPose(x, feet, z, x, feet + maxDist, z);
    }

    /** Floor and ceiling under the eye, for the debug line. */
    public void refresh(float x, float feet, float z) {
        sweepDown(x, feet + 2f, z, settings.stepDown() + 8f);
        floorY = best.ok ? best.y : Float.NaN;
        onGround = best.ok && best.walkable && feet - best.y <= settings.stepDown();
        groundId = best.ok ? best.hitId : 0;
        sweepUp(x, feet, z, settings.ceilingProbe());
        ceilY = best.ok ? best.y : Float.NaN;
    }

    private void collide(float x, float feet, float z, float dx, float dy, float dz) {
        float vx = dx;
        float vyMove = dy;
        float vz = dz;
        float px = x;
        float py = feet;
        float pz = z;
        float prevNx = 0f;
        float prevNy = 1f;
        float prevNz = 0f;
        boolean havePrev = false;
        float stepUp = settings.stepUp();
        float margin = settings.margin();
        float slope = settings.maxSlopeCos();
        for (int iter = 0; iter < 4; iter++) {
            float len = len3(vx, vyMove, vz);
            if (len < 1e-4f) {
                break;
            }
            if (vx != 0f || vz != 0f) {
                float fromY = py + settings.groundRayLift();
                boolean groundHit = world.ray(px + vx, fromY, pz + vz, px + vx, fromY - settings.rayLength(), pz + vz,
                    settings.group(), settings.slopeMask(), solidId, settings.debrisMass(), pushDir, rideOffset);
                // A ceiling is not a raised floor. Only a walkable hit can cancel the step.
                if (groundHit && rideOffset.y > slope
                    && pushDir.y > py + stepUp + settings.groundOffset() + 4f) {
                    markBlock("ledge");
                    vx = 0f;
                    vz = 0f;
                    continue;
                }
            }
            float body = fitCeiling(px, py, pz);
            sweepPose(px, py, pz, px + vx, py + vyMove, pz + vz, body);
            // Embedded at the slice start (astride a patch skirt): a sweep hits at zero
            // travel against the very sheet the capsule sits in, and the slide then keeps
            // it frozen in place. Treat that like a miss and let the capsule move on;
            // recover() pushes it back out at the end of the move. overlaps() overwrites
            // best, so save the sweep result and put it back when not embedded.
            boolean embeddedStart = false;
            if (best.ok && best.fraction < 1e-3f) {
                boolean sOk = best.ok;
                float sFrac = best.fraction;
                float sNx = best.nx;
                float sNy = best.ny;
                float sNz = best.nz;
                float sY = best.y;
                int sId = best.hitId;
                boolean sWalk = best.walkable;
                embeddedStart = overlaps(px, py, pz);
                if (!embeddedStart) {
                    best.ok = sOk;
                    best.fraction = sFrac;
                    best.nx = sNx;
                    best.ny = sNy;
                    best.nz = sNz;
                    best.y = sY;
                    best.hitId = sId;
                    best.walkable = sWalk;
                }
            }
            if (best.ok && !embeddedStart && settings.pushImpulse() > 0f) {
                world.pushDynamic(best.hitId, vx, vyMove, vz, settings.pushImpulse(), settings.pushMass());
            }
            if (!best.ok || embeddedStart) {
                boolean sunk = body < settings.height() - 0.5f;
                // Already embedded in geometry (standing astride a terrain-patch skirt, say):
                // the destination and segment checks then read the current overlap as a wall
                // in every direction and freeze the capsule forever. The sweep found nothing
                // ahead, so let an embedded capsule move on; recover() pushes it back out.
                boolean embedded = overlaps(px, py, pz);
                boolean refuse = false;
                if (!embedded) {
                    refuse = (!sunk && overlaps(px + vx, py + vyMove, pz + vz))
                        || world.blocked(px, py + body * 0.5f, pz, px + vx, py + vyMove + body * 0.5f, pz + vz,
                            settings.group(), settings.mask(), solidId, settings.debrisMass())
                        || world.blocked(px, py + body, pz, px + vx, py + vyMove + body, pz + vz,
                            settings.group(), settings.mask(), solidId, settings.debrisMass());
                }
                if (refuse) {
                    markBlock("refused");
                    break;
                }
                if (embeddedStart) {
                    markBlock("embedded");
                }
                px += vx;
                py += vyMove;
                pz += vz;
                break;
            }
            float frac = best.fraction;
            float nx = best.nx;
            float ny = best.ny;
            float nz = best.nz;
            float hitY = best.y;
            float travel = Math.max(0f, frac * len - margin);
            if (travel <= 0f) {
                markBlock("wall0");
            }
            float s = len > 1e-4f ? travel / len : 0f;
            px += vx * s;
            py += vyMove * s;
            pz += vz * s;
            // A walkable hit keeps the rest of this slice along the surface.
            // Stopping here dropped a longer step (shift) down to the first contact.
            boolean ground = ny > slope && hitY <= py + stepUp;
            if (ny > slope && !ground) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
            float remain = Math.max(0f, 1f - frac);
            if (!ground && ny > -0.5f && hitY - py < stepUp && len3(vx, 0f, vz) >= Math.abs(vyMove)) {
                if (tryStep(px, py, pz, vx * remain, vz * remain)) {
                    return;
                }
            }
            float fnx = nx;
            float fny = ny;
            float fnz = nz;
            if (fny > -0.2f && fny < slope) {
                fny = 0f;
                float h = (float) Math.hypot(fnx, fnz);
                if (h > 1e-4f) {
                    fnx /= h;
                    fnz /= h;
                }
            }
            float rvx = vx * remain;
            float rvy = vyMove * remain;
            float rvz = vz * remain;
            float cx = 0f;
            float cy = 0f;
            float cz = 0f;
            float cl = 0f;
            boolean seam = false;
            if (havePrev && prevNx * fnx + prevNy * fny + prevNz * fnz <= 0f) {
                cx = prevNy * fnz - prevNz * fny;
                cy = prevNz * fnx - prevNx * fnz;
                cz = prevNx * fny - prevNy * fnx;
                cl = len3(cx, cy, cz);
                if (cl < 1e-4f) {
                    break;
                }
                // Two vertical walls meet in an upright line, like a door and its
                // frame. Projecting the step onto that line cancels the walk and
                // leaves the capsule stuck on the corner. Slide on one wall instead.
                seam = Math.abs(cy) <= 0.7f * cl;
            }
            if (seam) {
                cx /= cl;
                cy /= cl;
                cz /= cl;
                float along = rvx * cx + rvy * cy + rvz * cz;
                vx = cx * along;
                vyMove = cy * along;
                vz = cz * along;
                float ax = prevNx + fnx;
                float ay = prevNy + fny;
                float az = prevNz + fnz;
                float al = len3(ax, ay, az);
                if (al > 1e-4f && frac <= 1e-3f) {
                    nudge(px, py, pz, ax / al, ay / al, az / al);
                    px = slid[0];
                    py = slid[1];
                    pz = slid[2];
                }
            } else {
                float into = rvx * fnx + rvy * fny + rvz * fnz;
                if (into < 0f) {
                    rvx -= fnx * into;
                    rvy -= fny * into;
                    rvz -= fnz * into;
                }
                vx = rvx;
                vyMove = rvy;
                vz = rvz;
                // No positional nudge after a real travel slide: the sweep already
                // stopped a margin short. Nudging every iteration shoves the capsule
                // off one face into the next and can cycle forever in a pocket
                // (tradehouse tapestry/stool corner). Only separate when the sweep
                // started already touching, so a parallel slide is not frozen at 0.
                if (frac <= 1e-3f) {
                    nudge(px, py, pz, fnx, fny, fnz);
                    px = slid[0];
                    py = slid[1];
                    pz = slid[2];
                }
            }
            // No-gravity wall slide must not ratchet upward: pressing
            // into a steep face converts horizontal input into climb
            // along the face every frame (swimming up cliffs), since
            // no gravity slices pull the capsule back down between
            // steps. Caller-driven vertical motion (dy > 0) slides free.
            if (settings.gravityScale() == 0f && dy <= 0f && fny < slope && vyMove > 0f) {
                vyMove = 0f;
            }
            if (vx * dx + vyMove * dy + vz * dz <= 0f) {
                break;
            }
            havePrev = true;
            prevNx = nx;
            prevNy = ny;
            prevNz = nz;
        }
        setSlid(px, py, pz);
    }

    private boolean tryStep(float x, float feet, float z, float dx, float dz) {
        if (Math.abs(dx) < 1e-4f && Math.abs(dz) < 1e-4f) {
            return false;
        }
        float up = settings.stepUp();
        sweepUp(x, feet, z, settings.stepUp());
        if (best.ok) {
            up = Math.max(0f, best.y - (feet + settings.height()) - settings.margin());
        }
        if (up <= settings.margin() || overlaps(x, feet + up, z)) {
            return false;
        }
        sweepPose(x, feet + up, z, x + dx, feet + up, z + dz);
        if (best.ok || overlaps(x + dx, feet + up, z + dz)) {
            return false;
        }
        sweepDown(x + dx, feet + up + 2f, z + dz, up + settings.stepDown());
        if (best.ok && best.walkable && best.y <= feet + settings.stepUp() + 2f) {
            float land = best.y + settings.groundOffset();
            if (!overlaps(x + dx, land, z + dz)) {
                setSlid(x + dx, land, z + dz);
                return true;
            }
        }
        if (overlaps(x + dx, feet, z + dz)) {
            return false;
        }
        setSlid(x + dx, feet, z + dz);
        return true;
    }

    private void nudge(float x, float feet, float z, float nx, float ny, float nz) {
        float d = settings.margin() * 2f;
        sweepPose(x, feet, z, x + nx * d, feet + ny * d, z + nz * d);
        if (!best.ok) {
            if (overlaps(x + nx * d, feet + ny * d, z + nz * d)) {
                setSlid(x, feet, z);
            } else {
                setSlid(x + nx * d, feet + ny * d, z + nz * d);
            }
            return;
        }
        float travel = Math.max(0f, best.fraction * d - settings.margin());
        float s = d > 1e-4f ? travel / d : 0f;
        setSlid(x + nx * d * s, feet + ny * d * s, z + nz * d * s);
    }

    private void setSlid(float x, float feet, float z) {
        slid[0] = x;
        slid[1] = feet;
        slid[2] = z;
    }

    private boolean overlaps(float x, float feet, float z) {
        if (!deepest(x, feet, z)) {
            return false;
        }
        if (best.walkable && best.y <= feet + settings.stepUp() && best.depth < settings.radius() * 0.25f) {
            return false;
        }
        return best.depth > settings.margin() * 4f;
    }

    private void recover(float x, float feet, float z) {
        float px = x;
        float py = feet;
        float pz = z;
        float margin = settings.margin();
        float stepUp = settings.stepUp();
        float slope = settings.maxSlopeCos();
        for (int i = 0; i < 4; i++) {
            if (!deepest(px, py, pz)) {
                break;
            }
            float depth = best.depth;
            if (depth <= margin * 2f) {
                break;
            }
            boolean underFeet = best.y <= py + stepUp;
            if (best.walkable && underFeet) {
                py = Math.max(py, best.y + settings.groundOffset());
                continue;
            }
            float nx = best.nx;
            float ny = best.ny;
            float nz = best.nz;
            if (best.ny > slope && !underFeet) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
            float push = Math.min(depth + margin, 2f);
            float tx = px + nx * push;
            float ty = py + ny * push;
            float tz = pz + nz * push;
            sweepPose(px, py, pz, tx, ty, tz);
            if (best.ok && best.fraction > 0.05f) {
                float travel = Math.max(0f, best.fraction * push - margin);
                float s = push > 1e-4f ? travel / push : 0f;
                px += nx * push * s;
                py += ny * push * s;
                pz += nz * push * s;
                continue;
            }
            if (overlaps(tx, ty, tz)) {
                float worse = best.depth;
                if (worse >= depth - margin) {
                    break;
                }
            }
            px = tx;
            py = ty;
            pz = tz;
        }
        best.px = px;
        best.py = py;
        best.pz = pz;
    }

    private boolean deepest(float x, float feet, float z) {
        return world.deepest(x, feet + settings.halfHeight(), z, settings.group(), settings.mask(),
            settings.maxSlopeCos(), capsule, solidId, settings.debrisMass(), best);
    }

    /**
     * When the standing capsule is already through a low ceiling, sweep a shorter one
     * that still reaches the floor. The head stays in the ceiling, but a sideways step
     * can leave the pinch instead of being refused forever.
     *
     * @return the height of the shape the next sweep should use
     */
    private float fitCeiling(float x, float feet, float z) {
        if (capsule == null) {
            return settings.height();
        }
        // An upward sweep still reports a ceiling the capsule is already inside.
        sweepUp(x, feet, z, settings.stepUp());
        // Below the eyes this is a step or a ramp, not a roof.
        if (!best.ok || best.y <= feet + settings.eyeHeight() || Math.abs(best.ny) <= settings.maxSlopeCos()) {
            return settings.height();
        }
        float fit = (float) Math.floor(best.y - feet - settings.margin() - 1f);
        if (fit >= settings.height() - 0.5f || fit <= settings.radius() * 2f + 1f) {
            return settings.height();
        }
        if (fitted == null || fittedHeight != fit) {
            releaseFitted();
            fitted = world.acquireCapsule(settings.radius(), fit);
            fittedHeight = fit;
        }
        return fit;
    }

    private void releaseFitted() {
        if (fitted != null && world != null) {
            world.releaseCapsule(fitted);
        }
        fitted = null;
        fittedHeight = 0f;
    }

    private void sweepPose(float x0, float feet0, float z0, float x1, float feet1, float z1) {
        sweepPose(x0, feet0, z0, x1, feet1, z1, settings.height());
    }

    private void sweepPose(float x0, float feet0, float z0, float x1, float feet1, float z1, float body) {
        float half = body * 0.5f;
        btCapsuleShape shape = body < settings.height() - 0.5f && fitted != null ? fitted : capsule;
        world.sweepCenters(x0, feet0 + half, z0, x1, feet1 + half, z1, settings.group(), settings.mask(),
            settings.maxSlopeCos(), shape, solidId, settings.debrisMass(), best);
    }

    private static float len3(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
