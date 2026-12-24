package io.github.sosgames.engine.gl;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.glutils.GLVersion;
import com.badlogic.gdx.utils.BufferUtils;

import io.github.sosgames.engine.gl.GpuQueryBackend;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * LWJGL side of the pass timer. Each ring slot is a pair of GL_TIMESTAMP
 * queries. available() does not call into GL until the stamp is three frames
 * old, and it never waits on the result. A fresh query is the one that used
 * to stall Seyda Neen.
 */
public final class LwjglTimestampQueries implements GpuQueryBackend {
    /** Core in GL 3.3. libGDX’s GL30 constants stop before it. */
    static final int GL_TIMESTAMP = 0x8E28;
    /** Do not touch a query younger than this. Polling a fresh one can stall. */
    private static final int MIN_AGE = 3;

    private final int[] startId;
    private final int[] endId;
    private final int[] endFrame;
    private MethodHandle queryCounter;
    private MethodHandle queryAvailable;
    private MethodHandle queryResult;
    private boolean ready;
    private boolean failed;
    private int frame;

    public LwjglTimestampQueries(int capacity) {
        startId = new int[capacity];
        endId = new int[capacity];
        endFrame = new int[capacity];
        Arrays.fill(endFrame, -1);
    }

    public boolean ready() {
        return ready && !failed;
    }

    public boolean failed() {
        return failed;
    }

    /** Frame the pass timer is on. end() records this so age can be checked with no GL call. */
    public void note(int frame) {
        this.frame = frame;
    }

    public boolean init() {
        if (ready || failed) {
            return ready && !failed;
        }
        if (Gdx.gl30 == null || Gdx.graphics == null) {
            return false;
        }
        GLVersion ver = Gdx.graphics.getGLVersion();
        if (ver == null || !ver.isVersionEqualToOrHigher(3, 3)) {
            log("timer queries need GL 3.3");
            return false;
        }
        if (!bindCounter() || !probe()) {
            return false;
        }
        int count = startId.length * 2;
        IntBuffer ids = BufferUtils.newIntBuffer(count);
        Gdx.gl30.glGenQueries(count, ids);
        ids.position(0);
        boolean idsOk = true;
        for (int slot = 0; slot < startId.length; slot++) {
            int start = ids.get();
            int end = ids.get();
            startId[slot] = start;
            endId[slot] = end;
            if (start == 0 || end == 0) {
                idsOk = false;
            }
        }
        if (!idsOk || Gdx.gl.glGetError() != GL20.GL_NO_ERROR) {
            drainErrors();
            deleteAll();
            drainErrors();
            log("timer queries unavailable");
            return false;
        }
        ready = true;
        return true;
    }

    public void dispose() {
        if (!ready || Gdx.gl30 == null) {
            ready = false;
            return;
        }
        deleteAll();
        ready = false;
    }

    /** New query ids. Does not read the old result, so a stuck stamp cannot stall. */
    public void recycle(int slot) {
        if (!ready || Gdx.gl30 == null) {
            return;
        }
        IntBuffer ids = BufferUtils.newIntBuffer(2);
        if (startId[slot] != 0) {
            ids.put(startId[slot]);
        }
        if (endId[slot] != 0) {
            ids.put(endId[slot]);
        }
        int n = ids.position();
        startId[slot] = 0;
        endId[slot] = 0;
        endFrame[slot] = -1;
        if (n == 0) {
            return;
        }
        ids.flip();
        Gdx.gl30.glDeleteQueries(n, ids);
        ids.clear();
        Gdx.gl30.glGenQueries(n, ids);
        ids.position(0);
        if (ids.hasRemaining()) {
            startId[slot] = ids.get();
        }
        if (ids.hasRemaining()) {
            endId[slot] = ids.get();
        }
        if (startId[slot] == 0 || endId[slot] == 0) {
            failed = true;
            log("timestamp queries stopped");
        }
    }

    @Override
    public void begin(int slot) {
        if (!stampBegin(slot)) {
            failed = true;
        }
    }

    /** @return false when the start stamp did not land. The caller should drop the ring slot. */
    boolean stampBegin(int slot) {
        endFrame[slot] = -1;
        return stamp(startId[slot]);
    }

    /** @return false when the end stamp did not land. */
    boolean stampEnd(int slot) {
        if (!stamp(endId[slot])) {
            return false;
        }
        endFrame[slot] = frame;
        return true;
    }

    @Override
    public void end(int slot) {
        if (!stampEnd(slot)) {
            failed = true;
        }
    }

    @Override
    public boolean available(int slot) {
        int ended = endFrame[slot];
        if (ended < 0 || failed || !ready) {
            return false;
        }
        if (frame - ended < MIN_AGE) {
            return false;
        }
        return queryReady(startId[slot]) && queryReady(endId[slot]);
    }

    @Override
    public long nanos(int slot) {
        long start = readTicks(startId[slot]);
        long end = readTicks(endId[slot]);
        long delta = end - start;
        return delta < 0L ? 0L : delta;
    }

    private boolean queryReady(int id) {
        if (failed || id == 0) {
            return false;
        }
        try {
            return (int) queryAvailable.invokeExact(id, GL30.GL_QUERY_RESULT_AVAILABLE) != 0;
        } catch (Throwable t) {
            failed = true;
            log("timestamp queries stopped");
            return false;
        }
    }

    private long readTicks(int id) {
        try {
            return (long) queryResult.invokeExact(id, GL30.GL_QUERY_RESULT);
        } catch (Throwable t) {
            failed = true;
            log("timestamp queries stopped");
            return 0L;
        }
    }

    private boolean stamp(int id) {
        if (failed || id == 0) {
            return false;
        }
        try {
            queryCounter.invokeExact(id, GL_TIMESTAMP);
            return true;
        } catch (Throwable t) {
            failed = true;
            log("timestamp queries stopped");
            return false;
        }
    }

    private boolean bindCounter() {
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            queryCounter = lookup.findStatic(
                Class.forName("org.lwjgl.opengl.GL33"),
                "glQueryCounter",
                MethodType.methodType(void.class, int.class, int.class));
            queryAvailable = lookup.findStatic(
                Class.forName("org.lwjgl.opengl.GL15"),
                "glGetQueryObjectui",
                MethodType.methodType(int.class, int.class, int.class));
            queryResult = lookup.findStatic(
                Class.forName("org.lwjgl.opengl.GL33"),
                "glGetQueryObjectui64",
                MethodType.methodType(long.class, int.class, int.class));
            return true;
        } catch (ReflectiveOperationException e) {
            log("timestamp queries unavailable");
            return false;
        }
    }

    private boolean probe() {
        IntBuffer one = BufferUtils.newIntBuffer(1);
        Gdx.gl30.glGenQueries(1, one);
        int id = one.get(0);
        if (id == 0) {
            log("timer queries unavailable");
            return false;
        }
        drainErrors();
        boolean stamped = stamp(id);
        int err = Gdx.gl.glGetError();
        one.position(0);
        one.limit(1);
        one.put(0, id);
        one.position(0);
        Gdx.gl30.glDeleteQueries(1, one);
        drainErrors();
        if (!stamped || err != GL20.GL_NO_ERROR) {
            log("timer queries unavailable (" + err + ")");
            return false;
        }
        return true;
    }

    private void deleteAll() {
        if (Gdx.gl30 == null) {
            return;
        }
        IntBuffer ids = BufferUtils.newIntBuffer(startId.length * 2);
        for (int slot = 0; slot < startId.length; slot++) {
            if (startId[slot] != 0) {
                ids.put(startId[slot]);
                startId[slot] = 0;
            }
            if (endId[slot] != 0) {
                ids.put(endId[slot]);
                endId[slot] = 0;
            }
            endFrame[slot] = -1;
        }
        int n = ids.position();
        if (n > 0) {
            ids.flip();
            Gdx.gl30.glDeleteQueries(n, ids);
        }
    }

    private static void drainErrors() {
        if (Gdx.gl == null) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            if (Gdx.gl.glGetError() == GL20.GL_NO_ERROR) {
                return;
            }
        }
    }

    private static void log(String message) {
        if (Gdx.app != null) {
            Gdx.app.log("GpuPassTimer", message);
        }
    }
}
