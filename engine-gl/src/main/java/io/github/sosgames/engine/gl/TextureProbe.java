package io.github.sosgames.engine.gl;

/** Cache the {@code gl.textures} command reads. */
public final class TextureProbe {
    private static volatile TextureCache cache;

    private TextureProbe() {
    }

    public static void bind(TextureCache cache) {
        TextureProbe.cache = cache;
    }

    public static TextureCache cache() {
        return cache;
    }
}
