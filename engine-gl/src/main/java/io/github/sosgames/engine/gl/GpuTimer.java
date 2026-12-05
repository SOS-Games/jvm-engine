package io.github.sosgames.engine.gl;

/**
 * Several named intervals may be open at once. {@link #tryBegin} returns the slot
 * index, and {@link #end} closes that slot. Completed queries land in the ring
 * without waiting. Nothing here allocates after construction.
 */
public final class GpuTimer {
    private final GpuTimerRing ring;
    private final GpuQueryBackend backend;
    private final boolean[] open;

    public GpuTimer(int capacity, GpuQueryBackend backend) {
        if (backend == null) {
            throw new IllegalArgumentException("backend");
        }
        this.ring = new GpuTimerRing(capacity);
        this.backend = backend;
        this.open = new boolean[capacity];
    }

    public GpuTimerRing ring() {
        return ring;
    }

    public void frame(int frame) {
        ring.frame(frame);
    }

    /** @return the slot index, or {@code -1} when the ring is full */
    public int tryBegin(String label) {
        int slot = ring.tryBegin(label);
        if (slot < 0) {
            return -1;
        }
        open[slot] = true;
        backend.begin(slot);
        return slot;
    }

    /** @return the slot that was closed */
    public int end(int slot) {
        if (!isOpen(slot)) {
            throw new IllegalStateException("no GPU interval is open");
        }
        backend.end(slot);
        open[slot] = false;
        return slot;
    }

    /** Drops one slot that is still on the GPU. It is not stored as a sample. */
    public void discard(int slot) {
        ring.discard(slot);
        if (slot >= 0 && slot < open.length) {
            open[slot] = false;
        }
    }

    /** @return how many awaiting slots were dropped */
    public int expire(int maxAgeFrames) {
        int n = ring.expire(maxAgeFrames);
        for (int i = 0; i < open.length; i++) {
            if (open[i] && !ring.awaiting(i)) {
                open[i] = false;
            }
        }
        return n;
    }

    /**
     * Reads one ended slot when its query is ready and stores that sample.
     *
     * @return the nanos, or {@code -1} when the slot is still open or not ready
     */
    public long resolve(int slot) {
        if (slot < 0 || slot >= open.length || open[slot] || !ring.awaiting(slot)) {
            return -1L;
        }
        if (!backend.available(slot)) {
            return -1L;
        }
        long nanos = backend.nanos(slot);
        ring.complete(slot, nanos);
        return nanos;
    }

    /** Marks ended slots whose queries are ready. Does not wait, and does not touch open intervals. */
    public int poll() {
        int resolved = 0;
        for (int i = 0; i < ring.capacity(); i++) {
            if (resolve(i) >= 0L) {
                resolved++;
            }
        }
        return resolved;
    }

    private boolean isOpen(int slot) {
        return slot >= 0 && slot < open.length && open[slot];
    }
}
