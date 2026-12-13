package io.github.sosgames.engine.gl;

/** Framebuffer creation behind an interface, so targets stay headless-testable. */
public interface RenderTargetBackend {
    /** Create the framebuffer and its attachments. Returns a handle for {@link #dispose}. */
    int create(RenderTargetDesc desc, int width, int height);

    void dispose(int handle);
}
