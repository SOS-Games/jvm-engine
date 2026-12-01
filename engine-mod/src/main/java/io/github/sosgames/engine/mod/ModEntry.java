package io.github.sosgames.engine.mod;

import java.util.ArrayList;
import java.util.List;

/** A manifest plus the sources it contributes, in mount order. Later sources in the list win inside the mod. */
public record ModEntry(ModManifest manifest, List<VfsSource> sources) {
    public ModEntry {
        if (manifest == null) {
            throw new IllegalArgumentException("manifest");
        }
        if (sources == null) {
            throw new IllegalArgumentException("sources");
        }
        ArrayList<VfsSource> copy = new ArrayList<>(sources.size());
        for (int i = 0; i < sources.size(); i++) {
            VfsSource source = sources.get(i);
            if (source == null) {
                throw new IllegalArgumentException("source");
            }
            copy.add(source);
        }
        sources = List.copyOf(copy);
    }
}
