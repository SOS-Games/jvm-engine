package io.github.sosgames.engine.gl;

/**
 * Fixed ring of GPU timer slots. {@link #tryBegin} never waits: a full ring returns {@code -1}.
 * {@link #poll} releases the oldest ready prefix and leaves a newer result queued
 * until the older slot completes, so samples stay in begin order.
 * {@link #discard} and {@link #expire} drop a slot that is still on the GPU.
 * A drop is counted and is not stored as a sample.
 */
public final class GpuTimerRing {
    private final Slot[] slots;
    private int write;
    private int oldest;
    private int count;
    private int dropped;
    private int frame;

    public GpuTimerRing(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be >= 1");
        }
        slots = new Slot[capacity];
        for (int i = 0; i < capacity; i++) {
            slots[i] = new Slot();
        }
    }

    public int capacity() {
        return slots.length;
    }

    public int occupied() {
        return count;
    }

    /** Slots removed by {@link #discard} or {@link #expire}. Not samples. */
    public int dropped() {
        return dropped;
    }

    /** Frame number stored on the next {@link #tryBegin}. {@link #expire} subtracts it. */
    public void frame(int frame) {
        this.frame = frame;
    }

    public int frame() {
        return frame;
    }

    /** @return the slot index, or {@code -1} when every slot is still occupied */
    public int tryBegin(String label) {
        if (count == slots.length) {
            return -1;
        }
        int start = write;
        while (slots[write].occupied()) {
            write = (write + 1) % slots.length;
            if (write == start) {
                return -1;
            }
        }
        Slot slot = slots[write];
        slot.inFlight = true;
        slot.ready = false;
        slot.label = label == null ? "" : label;
        slot.nanos = 0L;
        slot.begunFrame = frame;
        int index = write;
        if (count == 0) {
            oldest = index;
        }
        write = (write + 1) % slots.length;
        count++;
        return index;
    }

    public boolean awaiting(int index) {
        Slot slot = slot(index);
        return slot.inFlight && !slot.ready;
    }

    public void complete(int index, long nanos) {
        Slot slot = slot(index);
        if (!slot.inFlight || slot.ready) {
            throw new IllegalStateException("slot " + index + " is not awaiting a result");
        }
        if (nanos < 0L) {
            throw new IllegalArgumentException("nanos");
        }
        slot.ready = true;
        slot.nanos = nanos;
    }

    /**
     * Removes one slot that is still on the GPU. The sample is not stored.
     * Later ready slots stay in begin order and can be polled.
     */
    public void discard(int index) {
        Slot slot = slot(index);
        if (!slot.inFlight || slot.ready) {
            throw new IllegalStateException("slot " + index + " is not awaiting a result");
        }
        free(index);
        dropped++;
    }

    /**
     * Drops awaiting slots whose begin frame is at least {@code maxAgeFrames} behind {@link #frame}.
     * Ready samples are left alone. A dropped slot is not completed.
     *
     * @return how many slots this call dropped
     */
    public int expire(int maxAgeFrames) {
        if (maxAgeFrames < 1) {
            throw new IllegalArgumentException("maxAgeFrames");
        }
        if (count == 0) {
            return 0;
        }
        int droppedNow = 0;
        int guard = count;
        int index = oldest;
        for (int n = 0; n < guard; n++) {
            int next = n + 1 < guard ? nextOccupied(index) : -1;
            Slot slot = slots[index];
            if (!slot.ready && frame - slot.begunFrame >= maxAgeFrames) {
                free(index);
                dropped++;
                droppedNow++;
            }
            if (next < 0) {
                break;
            }
            index = next;
        }
        return droppedNow;
    }

    public int readyCount() {
        int n = 0;
        if (count == 0) {
            return 0;
        }
        int index = oldest;
        int guard = count;
        for (int i = 0; i < guard; i++) {
            if (!slots[index].ready) {
                break;
            }
            n++;
            if (i + 1 >= guard) {
                break;
            }
            index = nextOccupied(index);
        }
        return n;
    }

    public String readyLabel(int prefixIndex) {
        return readySlot(prefixIndex).label;
    }

    public long readyNanos(int prefixIndex) {
        return readySlot(prefixIndex).nanos;
    }

    /**
     * Copies the oldest ready prefix into the output arrays and frees those slots.
     * Stops at the first slot that is still on the GPU. Discarded holes are skipped.
     */
    public int poll(long[] nanosOut, String[] labelsOut) {
        if (nanosOut == null || labelsOut == null) {
            throw new IllegalArgumentException("output");
        }
        int limit = Math.min(nanosOut.length, labelsOut.length);
        int n = 0;
        while (n < limit && count > 0 && slots[oldest].ready) {
            Slot slot = slots[oldest];
            nanosOut[n] = slot.nanos;
            labelsOut[n] = slot.label;
            free(oldest);
            n++;
        }
        return n;
    }

    private void free(int index) {
        Slot slot = slots[index];
        boolean wasOldest = index == oldest;
        slot.inFlight = false;
        slot.ready = false;
        slot.label = "";
        slot.nanos = 0L;
        slot.begunFrame = 0;
        count--;
        if (count == 0) {
            oldest = write;
            return;
        }
        if (wasOldest) {
            oldest = nextOccupied(index);
        }
    }

    private int nextOccupied(int from) {
        int index = from;
        for (int n = 0; n < slots.length; n++) {
            index = (index + 1) % slots.length;
            if (slots[index].occupied()) {
                return index;
            }
        }
        throw new IllegalStateException("occupied slot missing");
    }

    private Slot readySlot(int prefixIndex) {
        if (prefixIndex < 0 || count == 0) {
            throw new IndexOutOfBoundsException("ready sample " + prefixIndex);
        }
        int index = oldest;
        int guard = count;
        for (int i = 0; i < guard; i++) {
            if (!slots[index].ready) {
                break;
            }
            if (i == prefixIndex) {
                return slots[index];
            }
            if (i + 1 >= guard) {
                break;
            }
            index = nextOccupied(index);
        }
        throw new IndexOutOfBoundsException("ready sample " + prefixIndex);
    }

    private Slot slot(int index) {
        if (index < 0 || index >= slots.length) {
            throw new IndexOutOfBoundsException("slot " + index);
        }
        return slots[index];
    }

    private static final class Slot {
        String label = "";
        long nanos;
        int begunFrame;
        boolean inFlight;
        boolean ready;

        boolean occupied() {
            return inFlight;
        }
    }
}
