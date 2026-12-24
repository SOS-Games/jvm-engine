package io.github.sosgames.engine.gl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Slices one DDS file into a {@link DdsImage}. CPU-only and headless:
 * bytes in, levels out. Supports DXT1, DXT3, and DXT5 compressed images
 * plus uncompressed RGB/RGBA images with 8-bit channels, each with its
 * mip chain. Upload (including the mip-filter timing rules) is the
 * backend's job; see {@link TextureBackend}.
 */
public final class DdsParser {
    private DdsParser() {
    }

    /** Slice DDS bytes that were already read. {@code name} names the file in errors. */
    public static DdsImage parse(byte[] data, String name) {
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt() != 0x20534444) {
            throw new IllegalArgumentException("Not a DDS file: " + name);
        }
        int headerSize = buf.getInt();
        if (headerSize != 124) {
            throw new IllegalArgumentException("Bad DDS header size in " + name);
        }
        buf.getInt(); // flags
        int height = buf.getInt();
        int width = buf.getInt();
        buf.getInt(); // pitch
        buf.getInt(); // depth
        int mipMapCount = Math.max(1, buf.getInt());
        buf.position(buf.position() + 44); // reserved
        buf.getInt(); // pfSize
        int pfFlags = buf.getInt();
        int fourCC = buf.getInt();
        int rgbBits = buf.getInt();
        int rMask = buf.getInt();
        int gMask = buf.getInt();
        int bMask = buf.getInt();
        int aMask = buf.getInt();
        buf.position(4 + headerSize);

        boolean compressed = (pfFlags & 0x4) != 0;
        int format = 0;
        int bpp = 0;
        List<ByteBuffer> levels = new ArrayList<>();
        if (compressed) {
            format = switch (fourCC) {
                case 0x31545844 -> DdsImage.FORMAT_DXT1;
                case 0x33545844 -> DdsImage.FORMAT_DXT3;
                case 0x35545844 -> DdsImage.FORMAT_DXT5;
                default -> throw new IllegalArgumentException("Unsupported DDS FourCC in " + name);
            };
            int blockSize = format == DdsImage.FORMAT_DXT1 ? 8 : 16;
            int w = width;
            int h = height;
            for (int level = 0; level < mipMapCount; level++) {
                int size = Math.max(1, (w + 3) / 4) * Math.max(1, (h + 3) / 4) * blockSize;
                levels.add(copyLevel(buf, size));
                w = Math.max(1, w / 2);
                h = Math.max(1, h / 2);
            }
        } else {
            bpp = rgbBits / 8;
            int w = width;
            int h = height;
            for (int level = 0; level < mipMapCount; level++) {
                int size = w * h * bpp;
                levels.add(copyLevel(buf, size));
                w = Math.max(1, w / 2);
                h = Math.max(1, h / 2);
            }
        }
        return new DdsImage(width, height, mipMapCount, compressed, format, bpp,
            rMask, gMask, bMask, aMask, levels);
    }

    private static ByteBuffer copyLevel(ByteBuffer buf, int size) {
        byte[] chunk = new byte[size];
        buf.get(chunk);
        ByteBuffer pixels = ByteBuffer.allocateDirect(size);
        pixels.put(chunk).flip();
        return pixels;
    }
}
