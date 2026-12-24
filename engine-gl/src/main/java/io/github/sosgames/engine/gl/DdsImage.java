package io.github.sosgames.engine.gl;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * One decoded DDS texture: dimensions and mip levels sliced out of the
 * file bytes, ready to upload. No GL ownership lives here; the level
 * buffers are direct so a backend can hand them straight to GL.
 * {@code format} is a GL compressed-format enum for DXT images and 0 for
 * uncompressed ones, where {@code bpp} (bytes per pixel) decides RGB
 * versus RGBA at upload, and the channel masks describe its layout
 * for CPU-side decoding (see {@link DdsDecode}).
 */
public final class DdsImage {
    /** DXT1 compressed format enum, as used by the upload path. */
    public static final int FORMAT_DXT1 = 0x83F0;
    /** DXT3 compressed format enum. */
    public static final int FORMAT_DXT3 = 0x83F2;
    /** DXT5 compressed format enum. */
    public static final int FORMAT_DXT5 = 0x83F3;

    public final int width;
    public final int height;
    public final int mipMapCount;
    public final boolean compressed;
    public final int format;
    public final int bpp;
    /** Channel masks from the pixel-format block; 0 for compressed images. */
    public final int rMask;
    public final int gMask;
    public final int bMask;
    public final int aMask;
    public final List<ByteBuffer> levels;

    public DdsImage(int width, int height, int mipMapCount, boolean compressed, int format, int bpp,
                    int rMask, int gMask, int bMask, int aMask, List<ByteBuffer> levels) {
        this.width = width;
        this.height = height;
        this.mipMapCount = mipMapCount;
        this.compressed = compressed;
        this.format = format;
        this.bpp = bpp;
        this.rMask = rMask;
        this.gMask = gMask;
        this.bMask = bMask;
        this.aMask = aMask;
        this.levels = levels;
    }

    /** True when this image can be uploaded: a positive width and at least one level. */
    public boolean usable() {
        return width > 0 && !levels.isEmpty();
    }

    /** DXT block size in bytes: 8 for DXT1, 16 for DXT3 and DXT5. */
    public int blockSize() {
        return format == FORMAT_DXT1 ? 8 : 16;
    }

    /** Total level bytes, the GPU-memory estimate for this texture. */
    public long bytes() {
        long total = 0;
        for (ByteBuffer level : levels) {
            total += level.remaining();
        }
        return total;
    }
}
