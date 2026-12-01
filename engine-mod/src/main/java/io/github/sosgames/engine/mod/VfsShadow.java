package io.github.sosgames.engine.mod;

/** An earlier layer that also provided a path the winner replaced. */
public record VfsShadow(String sourceId, String sourceName, String sourceType, String path) {
    public VfsShadow {
        if (sourceId == null || sourceName == null || sourceType == null || path == null) {
            throw new IllegalArgumentException("shadow");
        }
    }
}
