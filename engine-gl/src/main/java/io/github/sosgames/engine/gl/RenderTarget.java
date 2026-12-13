package io.github.sosgames.engine.gl;

import java.util.Objects;

/**
 * A live render target owned through a {@link RenderTargetBackend}. Created
 * at the description size. {@link #resizeScaled} sizes it from the
 * description scale, for example half the window. If the backend throws
 * during a resize, the target keeps its old size with no live handle
 * ({@code handle() < 0}) and a later resize retries the create.
 */
public final class RenderTarget {
    private final RenderTargetBackend backend;
    private final RenderTargetDesc desc;
    private int handle;
    private int width;
    private int height;
    private boolean disposed;

    RenderTarget(RenderTargetBackend backend, RenderTargetDesc desc) {
        this.backend = backend;
        this.desc = desc;
        this.width = desc.width();
        this.height = desc.height();
        this.handle = backend.create(desc, width, height);
    }

    public RenderTargetDesc desc() {
        return desc;
    }

    public int handle() {
        return handle;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean disposed() {
        return disposed;
    }

    public void resize(int width, int height) {
        if (disposed) {
            throw new IllegalStateException("disposed");
        }
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("size");
        }
        if (handle >= 0 && width == this.width && height == this.height) {
            return;
        }
        if (handle >= 0) {
            backend.dispose(handle);
            handle = -1;
        }
        int created = backend.create(desc, width, height);
        handle = created;
        this.width = width;
        this.height = height;
    }

    public void resizeScaled(int basisWidth, int basisHeight) {
        resize(desc.scaledWidth(basisWidth), desc.scaledHeight(basisHeight));
    }

    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        if (handle >= 0) {
            backend.dispose(handle);
            handle = -1;
        }
    }
}
