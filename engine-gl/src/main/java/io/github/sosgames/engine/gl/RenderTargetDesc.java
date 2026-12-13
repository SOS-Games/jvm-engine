package io.github.sosgames.engine.gl;

/**
 * CPU-side description of a render target. Creating one does not allocate a
 * framebuffer. {@code depthTexture} asks the backend for a depth texture
 * instead of a depth renderbuffer. {@code scale} sizes the target from a
 * basis size such as the window (half scale gives a half-window target with
 * the same aspect).
 */
public final class RenderTargetDesc {
    private final String name;
    private final int width;
    private final int height;
    private final String format;
    private final boolean depth;
    private final boolean depthTexture;
    private final int samples;
    private final double scale;

    private RenderTargetDesc(String name, int width, int height, String format, boolean depth,
                             boolean depthTexture, int samples, double scale) {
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
        if (!(scale > 0) || !Double.isFinite(scale)) {
            throw new IllegalArgumentException("scale");
        }
        this.name = name;
        this.width = width;
        this.height = height;
        this.format = format;
        this.depth = depth;
        this.depthTexture = depthTexture;
        this.samples = samples;
        this.scale = scale;
    }

    public static RenderTargetDesc rgba(String name, int width, int height) {
        return new RenderTargetDesc(name, width, height, "rgba8", true, false, 1, 1.0);
    }

    public static RenderTargetDesc rgbaFloat(String name, int width, int height) {
        return new RenderTargetDesc(name, width, height, "rgba32f", true, true, 1, 1.0);
    }

    public RenderTargetDesc format(String format) {
        return new RenderTargetDesc(name, width, height, format, depth, depthTexture, samples, scale);
    }

    public RenderTargetDesc depth(boolean depth) {
        return new RenderTargetDesc(name, width, height, format, depth, depthTexture, samples, scale);
    }

    public RenderTargetDesc depthTexture(boolean depthTexture) {
        return new RenderTargetDesc(name, width, height, format, depth, depthTexture, samples, scale);
    }

    public RenderTargetDesc samples(int samples) {
        return new RenderTargetDesc(name, width, height, format, depth, depthTexture, samples, scale);
    }

    public RenderTargetDesc scale(double scale) {
        return new RenderTargetDesc(name, width, height, format, depth, depthTexture, samples, scale);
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

    public boolean depthTexture() {
        return depthTexture;
    }

    public int samples() {
        return samples;
    }

    public double scale() {
        return scale;
    }

    public int scaledWidth(int basisWidth) {
        return scaled(basisWidth);
    }

    public int scaledHeight(int basisHeight) {
        return scaled(basisHeight);
    }

    private int scaled(int basis) {
        if (basis < 1) {
            throw new IllegalArgumentException("basis");
        }
        long value = Math.round(basis * scale);
        if (value > Integer.MAX_VALUE) {
            value = Integer.MAX_VALUE;
        }
        return (int) Math.max(1, value);
    }
}
