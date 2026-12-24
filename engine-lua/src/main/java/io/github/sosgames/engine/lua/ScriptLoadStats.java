package io.github.sosgames.engine.lua;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Load-time and (opt-in) runtime statistics for scripts, keyed by the
 * path a game passes to {@link LuaHost#load(String, String, String, List)}.
 * Load counters are always on: they cost a few nanosecond reads per script
 * load and nothing per frame. Runtime rows are recorded only while the
 * host profiler is enabled ({@link LuaHost#setProfilerEnabled(boolean)}).
 * One host is used from one thread (see {@link LuaHost}).
 */
public final class ScriptLoadStats {

    /** Per-path load totals. {@code cacheHits} counts instances after the
     *  first for a path: those are the compilations a prototype cache
     *  would have reused. */
    public record PathStats(String path, long instances, long cacheHits, long cacheMisses,
                            long readNs, long compileNs, long execNs, long envNs,
                            String lastError) {
        public long totalNs() {
            return readNs + compileNs + execNs + envNs;
        }
    }

    /** Per-path runtime totals, recorded only with the profiler on. */
    public record RuntimeStats(String path, long calls, long totalNs, long maxNs,
                               long instructions, long errors) {
        public double avgMs() {
            return calls == 0 ? 0.0 : totalNs / 1_000_000.0 / calls;
        }

        public long avgInstructions() {
            return calls == 0 ? 0 : instructions / calls;
        }
    }

    /** One recent script failure (bounded ring, newest last). */
    public record ErrorEntry(String script, String path, String message, int line) {
    }

    private static final int ERROR_RING = 64;

    private static final class MutablePath {
        long instances;
        long cacheHits;
        long cacheMisses;
        long readNs;
        long compileNs;
        long execNs;
        long envNs;
        String lastError;
    }

    private static final class MutableRuntime {
        long calls;
        long totalNs;
        long maxNs;
        long instructions;
        long errors;
    }

    private final Map<String, MutablePath> paths = new LinkedHashMap<>();
    private final Map<String, MutableRuntime> runtime = new LinkedHashMap<>();
    private final Deque<ErrorEntry> errors = new ArrayDeque<>();

    /** Source-read time for one load attempt of {@code path}. */
    public void noteRead(String path, long nanos) {
        if (nanos <= 0) {
            return;
        }
        pathStats(path).readNs += nanos;
    }

    void noteInstance(String path, long envNs, long compileNs, long execNs) {
        MutablePath stats = pathStats(path);
        if (stats.instances == 0) {
            stats.cacheMisses++;
        } else {
            stats.cacheHits++;
        }
        stats.instances++;
        stats.envNs += Math.max(0, envNs);
        stats.compileNs += Math.max(0, compileNs);
        stats.execNs += Math.max(0, execNs);
    }

    void notePathError(String path, String message) {
        if (path != null) {
            pathStats(path).lastError = message;
        }
    }

    void recordError(String script, String path, String message, int line) {
        if (errors.size() == ERROR_RING) {
            errors.pollFirst();
        }
        errors.addLast(new ErrorEntry(script, path, message, line));
        notePathError(path, message);
    }

    void noteRuntime(String path, long nanos, long instructions, boolean error) {
        MutableRuntime stats = runtime.computeIfAbsent(path, ignored -> new MutableRuntime());
        stats.calls++;
        stats.totalNs += Math.max(0, nanos);
        stats.maxNs = Math.max(stats.maxNs, nanos);
        stats.instructions += Math.max(0, instructions);
        if (error) {
            stats.errors++;
        }
    }

    public long instances() {
        long total = 0;
        for (MutablePath stats : paths.values()) {
            total += stats.instances;
        }
        return total;
    }

    /** Paths seen at all (reads and loads); includes require-only and failed paths. */
    public int uniquePaths() {
        return paths.size();
    }

    /** Paths with at least one loaded instance (the old "unique scripts" figure). */
    public int loadedUniquePaths() {
        int count = 0;
        for (MutablePath path : paths.values()) {
            if (path.instances > 0) {
                count++;
            }
        }
        return count;
    }

    public long cacheHits() {
        long total = 0;
        for (MutablePath stats : paths.values()) {
            total += stats.cacheHits;
        }
        return total;
    }

    public long cacheMisses() {
        long total = 0;
        for (MutablePath stats : paths.values()) {
            total += stats.cacheMisses;
        }
        return total;
    }

    /** Snapshot of per-path load totals, in first-seen order. */
    public List<PathStats> paths() {
        List<PathStats> out = new ArrayList<>(paths.size());
        for (Map.Entry<String, MutablePath> entry : paths.entrySet()) {
            MutablePath s = entry.getValue();
            out.add(new PathStats(entry.getKey(), s.instances, s.cacheHits, s.cacheMisses,
                    s.readNs, s.compileNs, s.execNs, s.envNs, s.lastError));
        }
        return out;
    }

    /** Snapshot of per-path runtime totals (profiler rows only). */
    public List<RuntimeStats> runtime() {
        List<RuntimeStats> out = new ArrayList<>(runtime.size());
        for (Map.Entry<String, MutableRuntime> entry : runtime.entrySet()) {
            MutableRuntime s = entry.getValue();
            out.add(new RuntimeStats(entry.getKey(), s.calls, s.totalNs, s.maxNs,
                    s.instructions, s.errors));
        }
        return out;
    }

    /** Recent failures, newest first. */
    public List<ErrorEntry> errors() {
        List<ErrorEntry> out = new ArrayList<>(errors.size());
        var it = errors.descendingIterator();
        while (it.hasNext()) {
            out.add(it.next());
        }
        return out;
    }

    public void clear() {
        paths.clear();
        runtime.clear();
        errors.clear();
    }

    private MutablePath pathStats(String path) {
        return paths.computeIfAbsent(path, ignored -> new MutablePath());
    }
}
