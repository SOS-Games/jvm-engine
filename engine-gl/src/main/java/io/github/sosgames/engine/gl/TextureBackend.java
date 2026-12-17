package io.github.sosgames.engine.gl;

/**
 * GL upload behind an interface. The game supplies the implementation
 * (its GL calls, filter and wrap setup, mip handling); the engine cache
 * owns lifetimes and forgets deleted ids in its {@link GlStateCache}.
 * Upload runs on the GL thread; delete runs wherever the cache is
 * disposed, which is also the GL thread in practice.
 */
public interface TextureBackend {
    /** Upload one decoded image and return its texture id. */
    int upload(DdsImage image);

    /** Delete one texture id previously returned by {@link #upload}. */
    void delete(int texture);
}
