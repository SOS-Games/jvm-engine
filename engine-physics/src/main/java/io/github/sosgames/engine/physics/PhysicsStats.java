package io.github.sosgames.engine.physics;

import com.badlogic.gdx.math.Vector3;

import io.github.sosgames.engine.console.Json;

import java.util.List;

/** JSON for the physics console. An unbound world is {@code bound: false}, not an error. */
public final class PhysicsStats {
    private static final Vector3 TMP = new Vector3();
    private static final Vector3 VEL = new Vector3();

    private PhysicsStats() {
    }

    public static Json.Obj stats(PhysicsWorld world) {
        if (world == null) {
            return Json.obj()
                .put("bound", false)
                .put("bodies", 0)
                .put("shapes", 0)
                .put("cacheHits", 0)
                .put("dynamic", 0)
                .put("kinematic", 0)
                .put("sleeping", 0)
                .put("stepMs", 0d)
                .put("substeps", 0);
        }
        return Json.obj()
            .put("bound", true)
            .put("bodies", world.bodyCount())
            .put("shapes", world.shapeCount())
            .put("cacheHits", world.cacheHits())
            .put("dynamic", world.dynamicCount())
            .put("kinematic", world.kinematicCount())
            .put("sleeping", world.sleepingCount())
            .put("stepMs", world.stepMs())
            .put("substeps", world.substeps());
    }

    public static Json.Obj bodies(PhysicsWorld world) {
        Json.Arr list = Json.arr();
        if (world != null) {
            List<PhysicsWorld.Tracked> rows = world.bodies();
            for (int i = 0; i < rows.size(); i++) {
                PhysicsWorld.Tracked row = rows.get(i);
                row.translation(TMP);
                row.velocity(VEL);
                list.add(Json.obj()
                    .put("id", row.id())
                    .put("type", row.type())
                    .put("group", row.group())
                    .put("mask", row.mask())
                    .put("x", TMP.x)
                    .put("y", TMP.y)
                    .put("z", TMP.z)
                    .put("mass", row.mass())
                    .put("sleeping", row.sleeping())
                    .put("vx", VEL.x)
                    .put("vy", VEL.y)
                    .put("vz", VEL.z)
                    .put("radius", row.radius())
                    .put("height", row.height()));
            }
        }
        return Json.obj().put("bound", world != null).put("bodies", list);
    }

    public static Json.Obj raycast(PhysicsWorld world, float x0, float y0, float z0, float x1, float y1, float z1) {
        if (world == null) {
            return Json.obj().put("bound", false).put("hit", false);
        }
        return raycast(world, x0, y0, z0, x1, y1, z1, world.rayGroup(), world.rayMask());
    }

    public static Json.Obj raycast(PhysicsWorld world, float x0, float y0, float z0, float x1, float y1, float z1,
        int group, int mask) {
        if (world == null) {
            return Json.obj().put("bound", false).put("hit", false);
        }
        Vector3 point = new Vector3();
        Vector3 normal = new Vector3();
        boolean hit = world.ray(x0, y0, z0, x1, y1, z1, group, mask, point, normal);
        Json.Obj data = Json.obj().put("bound", true).put("hit", hit);
        if (hit) {
            data.put("fraction", world.rayFraction())
                .put("x", point.x)
                .put("y", point.y)
                .put("z", point.z)
                .put("nx", normal.x)
                .put("ny", normal.y)
                .put("nz", normal.z);
        }
        return data;
    }
}
