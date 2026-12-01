package io.github.sosgames.engine.mod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Load order plus the virtual filesystem it mounts.
 * Base sources mount first. Each enabled mod then mounts its sources in the
 * order they were added, so a loose directory passed after a {@code .bsa}
 * overrides that archive, and a later mod overrides an earlier one.
 * Disabled mods stay in the list and do not contribute files.
 * <p>
 * Not thread-safe. One host is used from one thread.
 */
public final class ModHost implements AutoCloseable {
    private final ArrayList<VfsSource> bases = new ArrayList<>();
    private final ArrayList<ModEntry> mods = new ArrayList<>();
    private boolean closed;

    public ModHost addBase(VfsSource source) {
        ensureOpen();
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        bases.add(source);
        return this;
    }

    public ModHost add(ModManifest manifest, VfsSource... sources) {
        ensureOpen();
        if (manifest == null) {
            throw new IllegalArgumentException("manifest");
        }
        if (sources == null || sources.length == 0) {
            mods.add(new ModEntry(manifest, List.of()));
            return this;
        }
        ArrayList<VfsSource> copy = new ArrayList<>(sources.length);
        for (int i = 0; i < sources.length; i++) {
            if (sources[i] == null) {
                throw new IllegalArgumentException("source");
            }
            copy.add(sources[i]);
        }
        mods.add(new ModEntry(manifest, copy));
        return this;
    }

    public List<VfsSource> bases() {
        ensureOpen();
        return List.copyOf(bases);
    }

    public List<ModEntry> mods() {
        ensureOpen();
        return List.copyOf(mods);
    }

    public List<ModManifest> manifests() {
        ensureOpen();
        ArrayList<ModManifest> list = new ArrayList<>(mods.size());
        for (int i = 0; i < mods.size(); i++) {
            list.add(mods.get(i).manifest());
        }
        return List.copyOf(list);
    }

    public List<ModEntry> enabled() {
        ensureOpen();
        ArrayList<ModEntry> list = new ArrayList<>();
        for (int i = 0; i < mods.size(); i++) {
            if (mods.get(i).manifest().enabled()) {
                list.add(mods.get(i));
            }
        }
        return List.copyOf(list);
    }

    /**
     * A view of the mounted layers. Closing the view does not close the sources;
     * {@link #close()} does.
     */
    public LayeredVfs vfs() {
        ensureOpen();
        LayeredVfs vfs = new LayeredVfs(false);
        for (int i = 0; i < bases.size(); i++) {
            vfs.mount(bases.get(i));
        }
        for (int i = 0; i < mods.size(); i++) {
            ModEntry entry = mods.get(i);
            if (!entry.manifest().enabled()) {
                continue;
            }
            List<VfsSource> sources = entry.sources();
            for (int s = 0; s < sources.size(); s++) {
                vfs.mount(sources.get(s));
            }
        }
        return vfs;
    }

    public LoadReport validate() {
        ensureOpen();
        return LoadOrder.validate(manifests());
    }

    /**
     * Reorders enabled mods into {@link LoadOrder#sort(List)} order.
     * Disabled mods keep their relative order and move after the enabled ones.
     * The list is left unchanged when the report is not ok.
     */
    public LoadReport sortInPlace() {
        ensureOpen();
        LoadReport report = LoadOrder.sort(manifests());
        if (!report.ok()) {
            return report;
        }
        LinkedHashMap<String, ModEntry> enabled = new LinkedHashMap<>();
        ArrayList<ModEntry> disabled = new ArrayList<>();
        for (int i = 0; i < mods.size(); i++) {
            ModEntry entry = mods.get(i);
            if (entry.manifest().enabled()) {
                enabled.put(entry.manifest().fold(), entry);
            } else {
                disabled.add(entry);
            }
        }
        ArrayList<ModEntry> next = new ArrayList<>(mods.size());
        for (int i = 0; i < report.order().size(); i++) {
            ModEntry entry = enabled.get(ModManifest.fold(report.order().get(i)));
            if (entry == null) {
                throw new IllegalStateException("sorted id missing: " + report.order().get(i));
            }
            next.add(entry);
        }
        next.addAll(disabled);
        mods.clear();
        mods.addAll(next);
        return report;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (int i = bases.size() - 1; i >= 0; i--) {
            bases.get(i).close();
        }
        for (int i = mods.size() - 1; i >= 0; i--) {
            List<VfsSource> sources = mods.get(i).sources();
            for (int s = sources.size() - 1; s >= 0; s--) {
                sources.get(s).close();
            }
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new VfsException("mod host is closed");
        }
    }
}
