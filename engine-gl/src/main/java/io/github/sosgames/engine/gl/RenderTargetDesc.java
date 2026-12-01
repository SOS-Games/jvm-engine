package io.github.sosgames.engine.gl;

/** CPU-side description of a render target. Creating one does not allocate a framebuffer. */
public final class RenderTargetDesc {
    private final String name;
    private final int width;
    private final int height;
    private final String format;
    private final boolean depth;
    private final int samples;

    private RenderTargetDesc(String name, int width, int height, String format, boolean depth, int samples) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name");
        }
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("size");
        }
        if (format == null || format.isBlank()) {
            throw new IllegalArgumentException("format");
        }
        if (samples < 1) {
            throw new IllegalArgumentException("samples");
        }
        this.name = name;
        this.width = width;
        this.height = height;
        this.format = format;
        this.depth = depth;
        this.samples = samples;
    }

    public static RenderTargetDesc rgba(String name, int width, int height) {
        return new RenderTargetDesc(name, width, height, "rgba8", true, 1);
    }

    public RenderTargetDesc format(String format) {
        return new RenderTargetDesc(name, width, height, format, depth, samples);
    }

    public RenderTargetDesc depth(boolean depth) {
        return new RenderTargetDesc(name, width, height, format, depth, samples);
    }

    public RenderTargetDesc samples(int samples) {
        return new RenderTargetDesc(name, width, height, format, depth, samples);
    }

    public String name() {
        return name;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public String format() {
        return format;
    }

    public boolean depth() {
        return depth;
    }

    public int samples() {
        return samples;
    }
}
