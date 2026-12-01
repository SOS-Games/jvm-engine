package io.github.sosgames.engine.gl;

/** Opens one interval at a time and folds completed queries into the ring without waiting. */
public final class GpuTimer {
    private final GpuTimerRing ring;
    private final GpuQueryBackend backend;
    private int openSlot = -1;

    public GpuTimer(int capacity, GpuQueryBackend backend) {
        if (backend == null) {
            throw new IllegalArgumentException("backend");
        }
        this.ring = new GpuTimerRing(capacity);
        this.backend = backend;
    }

    public GpuTimerRing ring() {
        return ring;
    }

    /** @return false when the ring is full of in-flight queries */
    public boolean tryBegin(String label) {
        if (openSlot >= 0) {
            throw new IllegalStateException("a GPU interval is already open");
        }
        int slot = ring.tryBegin(label);
        if (slot < 0) {
            return false;
        }
        backend.begin(slot);
        openSlot = slot;
        return true;
    }

    public void end() {
        if (openSlot < 0) {
            throw new IllegalStateException("no GPU interval is open");
        }
        backend.end(openSlot);
        openSlot = -1;
    }

    /** Marks slots whose queries are ready. Does not wait on the ones that are not. */
    public int poll() {
        int resolved = 0;
        for (int i = 0; i < ring.capacity(); i++) {
            if (ring.awaiting(i) && backend.available(i)) {
                ring.complete(i, backend.nanos(i));
                resolved++;
            }
        }
        return resolved;
    }
}
