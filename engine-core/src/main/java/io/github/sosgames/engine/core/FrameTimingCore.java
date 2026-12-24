package io.github.sosgames.engine.core;

import java.util.Arrays;

/**
 * Rolling per-section frame timing: a 60-frame ring of frame
 * times plus last-frame section times, call counts, and the
 * slowest finished frame since reset. Section names are
 * injected by the game once; one index is the frame total
 * section. No allocation after construction: begin, end, and
 * endFrame reuse preallocated arrays. Median and hitch scans
 * copy into a reused scratch array and run only when asked.
 */
public final class FrameTimingCore {

    public static final int WINDOW = 60;

    private final String[] sectionNames;
    private final int frameSection;
    private final long[] sectionStart;
    private final long[] sectionNs;
    private final long[] lastSectionNs;
    private final int[] sectionCalls;
    private final int[] lastSectionCalls;
    private final float[] frameHist = new float[WINDOW];
    private final float[] histScratch = new float[WINDOW];
    private final float[] worstSectionMs;
    private int histIndex;
    private int histCount;
    private float fps;
    private float frameMs;
    private float frameMaxMs;
    private float frameP95Ms;
    private float worstFrameMs;

    public FrameTimingCore(String[] sectionNames, int frameSection) {
        if (sectionNames == null || sectionNames.length == 0) {
            throw new IllegalArgumentException("sectionNames must not be empty");
        }
        if (frameSection < 0 || frameSection >= sectionNames.length) {
            throw new IllegalArgumentException("frameSection out of range: " + frameSection);
        }
        this.sectionNames = sectionNames.clone();
        this.frameSection = frameSection;
        int count = sectionNames.length;
        this.sectionStart = new long[count];
        this.sectionNs = new long[count];
        this.lastSectionNs = new long[count];
        this.sectionCalls = new int[count];
        this.lastSectionCalls = new int[count];
        this.worstSectionMs = new float[count];
    }

    public int sectionCount() {
        return sectionNames.length;
    }

    public String sectionName(int section) {
        return sectionNames[section];
    }

    public int frameSection() {
        return frameSection;
    }

    public int windowSize() {
        return WINDOW;
    }

    public int sampleCount() {
        return histCount;
    }

    public void beginFrame() {
        Arrays.fill(sectionNs, 0L);
        Arrays.fill(sectionCalls, 0);
        begin(frameSection);
    }

    public void begin(int section) {
        sectionStart[section] = System.nanoTime();
    }

    public void end(int section) {
        sectionNs[section] += System.nanoTime() - sectionStart[section];
        sectionCalls[section]++;
    }

    /** Add an already-measured span, like SectionProfiler.record by name. */
    public void recordSectionNs(int section, long nanos) {
        sectionNs[section] += nanos;
        sectionCalls[section]++;
    }

    public void endFrame() {
        end(frameSection);
        System.arraycopy(sectionNs, 0, lastSectionNs, 0, sectionNs.length);
        System.arraycopy(sectionCalls, 0, lastSectionCalls, 0, sectionCalls.length);
        float nowMs = sectionNs[frameSection] / 1_000_000f;
        if (nowMs > worstFrameMs) {
            worstFrameMs = nowMs;
            for (int i = 0; i < sectionNs.length; i++) {
                worstSectionMs[i] = sectionNs[i] / 1_000_000f;
            }
        }
        frameHist[histIndex] = nowMs;
        histIndex = (histIndex + 1) % WINDOW;
        if (histCount < WINDOW) {
            histCount++;
        }
        float sum = 0f;
        float max = 0f;
        for (int i = 0; i < histCount; i++) {
            sum += frameHist[i];
            if (frameHist[i] > max) {
                max = frameHist[i];
            }
        }
        frameMs = histCount > 0 ? sum / histCount : 0f;
        frameMaxMs = max;
        fps = frameMs > 0.01f ? 1000f / frameMs : 0f;
        System.arraycopy(frameHist, 0, histScratch, 0, histCount);
        Arrays.sort(histScratch, 0, histCount);
        frameP95Ms = histCount > 0
                ? histScratch[Math.min(histCount - 1, (int) (histCount * 0.95f))] : 0f;
    }

    /** Forget measured samples and show the 60 fps seed until real frames replace them. */
    public void resetWindow() {
        float frame = 1000f / 60f;
        for (int i = 0; i < WINDOW; i++) {
            frameHist[i] = frame;
        }
        histCount = WINDOW;
        histIndex = 0;
        frameMs = frame;
        frameMaxMs = frame;
        fps = 60f;
        worstFrameMs = 0f;
        Arrays.fill(worstSectionMs, 0f);
    }

    public float fps() {
        return fps;
    }

    public float frameMs() {
        return frameMs;
    }

    public float frameMaxMs() {
        return frameMaxMs;
    }

    public float frameP95Ms() {
        return frameP95Ms;
    }

    public float worstFrameMs() {
        return worstFrameMs;
    }

    public float worstSectionMs(int section) {
        return worstSectionMs[section];
    }

    /** Last finished frame section time, milliseconds. */
    public float sectionMs(int section) {
        return lastSectionNs[section] / 1_000_000f;
    }

    public long lastSectionNs(int section) {
        return lastSectionNs[section];
    }

    public int lastSectionCalls(int section) {
        return lastSectionCalls[section];
    }

    /** Non-frame section with the largest last-frame time. First wins ties. */
    public int fattestIndex() {
        int best = -1;
        long bestNs = -1L;
        for (int i = 0; i < lastSectionNs.length; i++) {
            if (i == frameSection) {
                continue;
            }
            if (lastSectionNs[i] > bestNs) {
                bestNs = lastSectionNs[i];
                best = i;
            }
        }
        return best >= 0 ? best : frameSection;
    }

    /** Non-frame section with the largest worst-frame time. First wins ties. */
    public int worstFattestIndex() {
        int best = -1;
        float bestMs = -1f;
        for (int i = 0; i < worstSectionMs.length; i++) {
            if (i == frameSection) {
                continue;
            }
            if (worstSectionMs[i] > bestMs) {
                bestMs = worstSectionMs[i];
                best = i;
            }
        }
        return best >= 0 ? best : frameSection;
    }

    /** Window frames over 33 ms. Cold scan of the ring; no per-frame cost. */
    public int hitchCount33() {
        int hitches = 0;
        for (int i = 0; i < histCount; i++) {
            if (frameHist[i] > 33.0f) {
                hitches++;
            }
        }
        return hitches;
    }

    /** Median window frame, milliseconds. Cold sort into the reused scratch. */
    public float medianMs() {
        if (histCount == 0) {
            return 0f;
        }
        System.arraycopy(frameHist, 0, histScratch, 0, histCount);
        Arrays.sort(histScratch, 0, histCount);
        int mid = histCount / 2;
        if ((histCount & 1) == 1) {
            return histScratch[mid];
        }
        return (histScratch[mid - 1] + histScratch[mid]) * 0.5f;
    }
}
