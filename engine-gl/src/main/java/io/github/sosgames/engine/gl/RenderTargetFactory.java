package io.github.sosgames.engine.gl;

import java.util.Objects;

/** Creates {@link RenderTarget}s through a backend at the description size. */
public final class RenderTargetFactory {
    private RenderTargetFactory() {
    }

    public static RenderTarget create(RenderTargetBackend backend, RenderTargetDesc desc) {
        Objects.requireNonNull(backend, "backend");
        Objects.requireNonNull(desc, "desc");
        return new RenderTarget(backend, desc);
    }
}
