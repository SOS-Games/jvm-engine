package io.github.sosgames.engine.mod;

import java.util.List;

/**
 * The layer that won a path. {@link #path()} is that source's original spelling.
 * {@link #key()} is the case-folded form. {@link #shadowed()} is earlier providers,
 * earliest first.
 */
public record VfsHit(
        String key,
        String path,
        String sourceId,
        String sourceName,
        String sourceType,
        List<VfsShadow> shadowed) {
    public VfsHit {
        if (key == null || path == null || sourceId == null || sourceName == null || sourceType == null) {
            throw new IllegalArgumentException("hit");
        }
        shadowed = shadowed == null ? List.of() : List.copyOf(shadowed);
    }
}
