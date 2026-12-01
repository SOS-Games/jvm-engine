package io.github.sosgames.engine.mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** Case-insensitive path set. A later add replaces an earlier path that folds to the same key. */
final class PathIndex {
    private final LinkedHashMap<String, String> displayByKey = new LinkedHashMap<>();

    void add(String raw) {
        VfsPaths.Normal normal = VfsPaths.normalize(raw);
        displayByKey.put(normal.key(), normal.path());
    }

    String display(String raw) {
        return displayByKey.get(VfsPaths.normalize(raw).key());
    }

    List<String> list() {
        ArrayList<String> paths = new ArrayList<>(displayByKey.values());
        paths.sort(Comparator.naturalOrder());
        return List.copyOf(paths);
    }
}
