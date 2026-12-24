package io.github.sosgames.engine.threed;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Named render steps a renderer reports into for step-based
 * debugging. The game registers its own step names, targets,
 * and kinds at startup; this registry holds no game names.
 *
 * Firing rules: a step fires from {@link #report} only while
 * armed by a queued dump, a queued single step, or an
 * externally armed flag from the game. When the registered
 * latch step fires, the latch sets and later reports stop
 * until {@link #resetLatch}. A renderer with no listener set
 * captures on a true report return; a renderer with a
 * listener captures inside {@code onStep}.
 */
public final class StepRegistry {

    /** One registered step: name, render target label, and content kind. */
    public record Step(String name, String target, String kind) {
    }

    /** Capture callback for steps that fire. */
    public interface Listener {
        void onStep(Step step);
    }

    private final Map<String, Step> byName = new LinkedHashMap<>();
    private String latchStep;
    private Listener listener;
    private boolean dumped;
    private boolean dumpQueued;
    private String singleQueued;

    public Step register(String name, String target, String kind) {
        Step step = new Step(name, target, kind);
        byName.put(name, step);
        return step;
    }

    public Step register(Step step) {
        byName.put(step.name(), step);
        return step;
    }

    public List<Step> steps() {
        return new ArrayList<>(byName.values());
    }

    public Step byName(String name) {
        return byName.get(name);
    }

    /** Name of the step that sets the latch when it fires. */
    public void setLatchStep(String name) {
        this.latchStep = name;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isDumped() {
        return dumped;
    }

    public boolean isDumpQueued() {
        return dumpQueued;
    }

    public String singleQueued() {
        return singleQueued;
    }

    /** Queue a full dump sequence for the next reports. */
    public void queueDump() {
        dumpQueued = true;
    }

    public void cancelDump() {
        dumpQueued = false;
    }

    /** Queue one named step. Returns false when the name is not registered. */
    public boolean queueStep(String name) {
        if (!byName.containsKey(name)) {
            return false;
        }
        singleQueued = name;
        return true;
    }

    /** Re-arm after the latch fired. */
    public void resetLatch() {
        dumped = false;
    }

    /** Report a reached step point with no external arming. */
    public boolean report(String name) {
        return report(name, false);
    }

    /**
     * Report a reached step point. Fires the listener and
     * returns true when armed by queue, single step, or the
     * externally armed flag, and the latch has not fired.
     */
    public boolean report(String name, boolean externallyArmed) {
        Step step = byName.get(name);
        if (step == null || dumped) {
            return false;
        }
        if (!externallyArmed && !dumpQueued && !name.equals(singleQueued)) {
            return false;
        }
        if (listener != null) {
            listener.onStep(step);
        }
        if (name.equals(singleQueued)) {
            singleQueued = null;
        }
        if (name.equals(latchStep)) {
            dumped = true;
            dumpQueued = false;
        }
        return true;
    }

    /** True when any report could fire now: externally armed, dump queued, or a single step queued. */
    public boolean anyArmed(boolean externallyArmed) {
        return !dumped && (externallyArmed || dumpQueued || singleQueued != null);
    }

    /** True when a report for one of the named steps could fire now. */
    public boolean anyArmed(boolean externallyArmed, String... names) {
        if (dumped) {
            return false;
        }
        if (externallyArmed || dumpQueued) {
            return true;
        }
        if (singleQueued == null) {
            return false;
        }
        for (String name : names) {
            if (name.equals(singleQueued)) {
                return true;
            }
        }
        return false;
    }
}
