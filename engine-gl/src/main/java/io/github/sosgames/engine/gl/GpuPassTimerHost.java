package io.github.sosgames.engine.gl;

import com.badlogic.gdx.Gdx;

import java.util.Objects;

/**
 * GPU time for each named drawing pass, harvested without
 * waiting. The game injects section labels and names one
 * section as the preferred (water) section: a ready frame
 * that drew it wins over newer frames that did not, so a
 * glance at the harbor stays published until a newer look
 * at the water replaces it.
 *
 * Constructing the host binds its ring for {@code gl.timers}
 * through {@link GlProbe}. GL queries allocate lazily on the
 * first enabled frame. A game that leaves timers off should
 * not construct the host at all. Stamps at least three
 * frames old are read; a stamp pending at eight frames is
 * discarded and counted, never stored as zero.
 */
public final class GpuPassTimerHost {

    /** Published values go here. Section indexes match the injected labels. */
    public interface Listener {
        void onGpuMs(int section, float ms);

        void onGpuWaterFrame(boolean water);

        void onEnabled(boolean on);
    }

    private final String[] labels;
    private final int waterSection;
    private final Listener listener;
    private final int slots;
    private final int minAge;
    private final int dropAge;
    private final int keep;
    private final LwjglTimestampQueries queries;
    private final GpuTimer timer;
    private final int[][] ringSlot;
    private final boolean[][] issued;
    private final boolean[] slotLive;
    private final int[] serial;
    private final long[] oneNs = new long[1];
    private final String[] oneLabel = new String[1];
    private final float[] waterMs;
    private boolean allocated;
    private boolean failed;
    private boolean wasOn;
    private boolean parked;
    private int write = -1;
    private int open = -1;
    private int frameId;
    private boolean haveWater;

    public GpuPassTimerHost(String[] sectionLabels, int waterSection, Listener listener) {
        this(sectionLabels, waterSection, listener, 4, 3, 8);
    }

    public GpuPassTimerHost(String[] sectionLabels, int waterSection, Listener listener,
                            int slots, int minAge, int dropAge) {
        Objects.requireNonNull(sectionLabels, "sectionLabels");
        Objects.requireNonNull(listener, "listener");
        if (sectionLabels.length == 0) {
            throw new IllegalArgumentException("sectionLabels must not be empty");
        }
        if (waterSection < 0 || waterSection >= sectionLabels.length) {
            throw new IllegalArgumentException("waterSection out of range: " + waterSection);
        }
        if (slots < 1) {
            throw new IllegalArgumentException("slots must be at least 1");
        }
        this.labels = sectionLabels.clone();
        this.waterSection = waterSection;
        this.listener = listener;
        this.slots = slots;
        this.minAge = minAge;
        this.dropAge = dropAge;
        this.keep = sectionLabels.length;
        int ringSize = slots * sectionLabels.length * 2;
        this.queries = new LwjglTimestampQueries(ringSize);
        this.timer = new GpuTimer(ringSize, queries);
        this.ringSlot = new int[slots][sectionLabels.length];
        this.issued = new boolean[slots][sectionLabels.length];
        this.slotLive = new boolean[slots];
        this.serial = new int[slots];
        this.waterMs = new float[sectionLabels.length];
        for (int slot = 0; slot < slots; slot++) {
            for (int section = 0; section < sectionLabels.length; section++) {
                ringSlot[slot][section] = -1;
            }
        }
        GlProbe.bind(timer.ring());
    }

    public void beginFrame(boolean on) {
        if (!on) {
            if (wasOn) {
                abandon();
            }
            wasOn = false;
            parked = false;
            write = -1;
            haveWater = false;
            listener.onEnabled(false);
            listener.onGpuWaterFrame(false);
            return;
        }
        wasOn = true;
        if (failed || queries.failed()) {
            failed = true;
            write = -1;
            if (!parked) {
                abandon();
                parked = true;
            }
            listener.onEnabled(false);
            return;
        }
        parked = false;
        if (!allocated) {
            allocated = queries.init();
            failed = !allocated;
            if (!allocated) {
                write = -1;
                listener.onEnabled(false);
                return;
            }
        }
        listener.onEnabled(true);
        frameId++;
        queries.note(frameId);
        timer.frame(frameId);
        harvest();
        write = -1;
        for (int slot = 0; slot < slots; slot++) {
            if (!slotLive[slot]) {
                write = slot;
                break;
            }
        }
        if (write >= 0) {
            for (int section = 0; section < labels.length; section++) {
                issued[write][section] = false;
            }
        }
    }

    public void begin(int section) {
        if (failed || write < 0 || !queries.ready() || open >= 0) {
            return;
        }
        int idx = timer.tryBegin(labels[section]);
        if (idx < 0) {
            return;
        }
        ringSlot[write][section] = idx;
        if (queries.failed()) {
            failed = true;
            discardRing(write, section);
            return;
        }
        open = section;
    }

    public void end(int section) {
        if (open != section || write < 0) {
            return;
        }
        open = -1;
        int idx = ringSlot[write][section];
        if (idx < 0) {
            return;
        }
        timer.end(idx);
        if (queries.failed()) {
            failed = true;
            discardRing(write, section);
            return;
        }
        issued[write][section] = true;
    }

    /** Close this frame's slot. A pass that was not stamped stays at 0 ms. */
    public void finishFrame() {
        if (open >= 0) {
            open = -1;
        }
        if (write < 0) {
            return;
        }
        boolean any = false;
        for (int section = 0; section < labels.length; section++) {
            if (issued[write][section]) {
                any = true;
            } else {
                dropUnread(write, section);
            }
        }
        if (any) {
            slotLive[write] = true;
            serial[write] = frameId;
        }
        write = -1;
        settleRing();
    }

    public void dispose() {
        if (allocated && Gdx.gl30 != null) {
            queries.dispose();
        }
        allocated = false;
        if (GlProbe.ring() == timer.ring()) {
            GlProbe.bind(null);
        }
    }

    /** Drop in-flight slots without reading them, so turning timers off cannot stall. */
    private void abandon() {
        for (int slot = 0; slot < slots; slot++) {
            slotLive[slot] = false;
            for (int section = 0; section < labels.length; section++) {
                dropUnread(slot, section);
                issued[slot][section] = false;
            }
        }
        write = -1;
        open = -1;
        settleRing();
    }

    /**
     * Among frames old enough to touch, use the newest one that is ready.
     * A ready frame that drew the preferred section wins over a newer
     * frame that did not.
     */
    private void harvest() {
        int chosen = -1;
        for (int slot = 0; slot < slots; slot++) {
            if (!readyToRead(slot)) {
                continue;
            }
            boolean water = issued[slot][waterSection];
            boolean chosenWater = chosen >= 0 && issued[chosen][waterSection];
            if (chosen < 0 || (water && !chosenWater) || (water == chosenWater && serial[slot] > serial[chosen])) {
                chosen = slot;
            }
        }
        for (int slot = 0; slot < slots; slot++) {
            if (!slotLive[slot] || slot == chosen) {
                continue;
            }
            int age = frameId - serial[slot];
            if (chosen >= 0 && serial[slot] > serial[chosen]) {
                if (age >= dropAge && !resultsReady(slot)) {
                    retire(slot);
                }
                continue;
            }
            if (age < minAge) {
                continue;
            }
            if (chosen < 0) {
                if (age >= dropAge) {
                    retire(slot);
                }
                continue;
            }
            if (resultsReady(slot)) {
                release(slot);
            } else {
                retire(slot);
            }
        }
        if (chosen >= 0) {
            publish(chosen);
        }
        settleRing();
    }

    private boolean readyToRead(int slot) {
        return slotLive[slot] && frameId - serial[slot] >= minAge && resultsReady(slot);
    }

    private boolean resultsReady(int slot) {
        for (int section = 0; section < labels.length; section++) {
            if (!issued[slot][section]) {
                continue;
            }
            int idx = ringSlot[slot][section];
            if (idx < 0 || !queries.available(idx)) {
                return false;
            }
        }
        return true;
    }

    private void publish(int slot) {
        boolean water = issued[slot][waterSection];
        for (int section = 0; section < labels.length; section++) {
            float ms = 0f;
            if (issued[slot][section]) {
                int idx = ringSlot[slot][section];
                long delta = idx >= 0 ? timer.resolve(idx) : -1L;
                if (delta < 0L) {
                    delta = 0L;
                }
                ms = delta / 1_000_000f;
            }
            if (water) {
                waterMs[section] = ms;
            } else if (!haveWater) {
                listener.onGpuMs(section, ms);
            }
        }
        if (queries.failed()) {
            failed = true;
        }
        if (water) {
            haveWater = true;
            for (int section = 0; section < labels.length; section++) {
                listener.onGpuMs(section, waterMs[section]);
            }
        }
        listener.onGpuWaterFrame(haveWater);
        release(slot);
    }

    private void release(int slot) {
        slotLive[slot] = false;
        for (int section = 0; section < labels.length; section++) {
            discardRing(slot, section);
            issued[slot][section] = false;
        }
    }

    /** Drop a stamp that never became ready. New query ids so the slot can be used again. */
    private void retire(int slot) {
        for (int section = 0; section < labels.length; section++) {
            int idx = ringSlot[slot][section];
            if (idx >= 0) {
                queries.recycle(idx);
            }
        }
        release(slot);
    }

    /**
     * A ready query is stored as a real sample. One that is still on the GPU
     * is discarded and counted, not stored as 0 ns.
     */
    private void discardRing(int slot, int section) {
        int idx = ringSlot[slot][section];
        ringSlot[slot][section] = -1;
        if (idx < 0 || !timer.ring().awaiting(idx)) {
            return;
        }
        if (timer.resolve(idx) < 0L) {
            timer.discard(idx);
        }
    }

    /** Free a slot without asking the driver, so turning timers off cannot stall. */
    private void dropUnread(int slot, int section) {
        int idx = ringSlot[slot][section];
        ringSlot[slot][section] = -1;
        if (idx >= 0 && timer.ring().awaiting(idx)) {
            timer.discard(idx);
        }
    }

    private void settleRing() {
        while (timer.ring().readyCount() > keep) {
            timer.ring().poll(oneNs, oneLabel);
        }
    }
}
