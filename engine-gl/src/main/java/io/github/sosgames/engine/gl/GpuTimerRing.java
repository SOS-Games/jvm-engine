package io.github.sosgames.engine.gl;

/**
 * Fixed ring of GPU timer slots. {@link #tryBegin} never waits: a full ring returns {@code -1}.
 * {@link #poll} releases the oldest ready prefix and leaves a newer result queued
 * until the older slot completes, so samples stay in begin order.
 */
public final class GpuTimerRing {
    private final Slot[] slots;
    private int write;
    private int count;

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

    /** @return the slot index, or {@code -1} when every slot is still occupied */
    public int tryBegin(String label) {
        if (count == slots.length) {
            return -1;
        }
        Slot slot = slots[write];
        slot.inFlight = true;
        slot.ready = false;
        slot.label = label == null ? "" : label;
        slot.nanos = 0L;
        int index = write;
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

    public int readyCount() {
        int n = 0;
        int index = oldest();
        for (int i = 0; i < count; i++) {
            if (!slots[index].ready) {
                break;
            }
            n++;
            index = (index + 1) % slots.length;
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
     * Stops at the first slot that is still on the GPU.
     */
    public int poll(long[] nanosOut, String[] labelsOut) {
        if (nanosOut == null || labelsOut == null) {
            throw new IllegalArgumentException("output");
        }
        int limit = Math.min(nanosOut.length, labelsOut.length);
        int n = 0;
        while (n < limit && count > 0) {
            Slot slot = slots[oldest()];
            if (!slot.ready) {
                break;
            }
            nanosOut[n] = slot.nanos;
            labelsOut[n] = slot.label;
            slot.inFlight = false;
            slot.ready = false;
            slot.label = "";
            slot.nanos = 0L;
            count--;
            n++;
        }
        return n;
    }

    private Slot readySlot(int prefixIndex) {
        if (prefixIndex < 0 || prefixIndex >= readyCount()) {
            throw new IndexOutOfBoundsException("ready sample " + prefixIndex);
        }
        int index = oldest();
        for (int i = 0; i < prefixIndex; i++) {
            index = (index + 1) % slots.length;
        }
        return slots[index];
    }

    private int oldest() {
        return (write - count + slots.length) % slots.length;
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
        boolean inFlight;
        boolean ready;
    }
}
