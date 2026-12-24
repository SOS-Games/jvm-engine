package io.github.sosgames.engine.gl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * CPU-side decode of {@link DdsImage} level 0 to RGBA bytes:
 * DXT1/3/5 blocks and uncompressed masked pixels, first mip
 * only, row-major from the top-left. This is the pixel path
 * menu and icon art uses; the GPU upload path in
 * {@link TextureBackend} never decodes. Channel expansion is
 * v*255/max with truncating division, matching the decoder
 * this replaced in the game.
 */
public final class DdsDecode {
    private DdsDecode() {
    }

    /** Decode level 0 to width*height*4 RGBA bytes; empty when unusable. */
    public static byte[] decodeRgba(DdsImage image) {
        if (image == null || image.width <= 0 || image.height <= 0 || image.levels.isEmpty()) {
            return new byte[0];
        }
        ByteBuffer buf = image.levels.get(0).duplicate().order(ByteOrder.LITTLE_ENDIAN);
        byte[] rgba = new byte[image.width * image.height * 4];
        if (image.compressed) {
            decodeDxt(buf, rgba, image.width, image.height, image.format);
        } else {
            decodeRaw(buf, rgba, image.width, image.height, image.bpp,
                image.rMask, image.gMask, image.bMask, image.aMask);
        }
        return rgba;
    }

    private static void decodeRaw(ByteBuffer buf, byte[] rgba, int width, int height,
                                  int bytesPerPixel, int rMask, int gMask, int bMask, int aMask) {
        for (int i = 0; i < width * height; i++) {
            int p = 0;
            for (int k = 0; k < bytesPerPixel; k++) {
                p |= (buf.get() & 0xFF) << (k * 8);
            }
            int o = i * 4;
            rgba[o] = (byte) channel(p, rMask);
            rgba[o + 1] = (byte) channel(p, gMask);
            rgba[o + 2] = (byte) channel(p, bMask);
            rgba[o + 3] = (byte) (aMask == 0 ? 255 : channel(p, aMask));
        }
    }

    private static int channel(int pixel, int mask) {
        if (mask == 0) {
            return 0;
        }
        int shift = Integer.numberOfTrailingZeros(mask);
        int bits = Integer.bitCount(mask);
        int v = (pixel & mask) >>> shift;
        int max = (1 << bits) - 1;
        return max == 0 ? 0 : v * 255 / max;
    }

    private static void decodeDxt(ByteBuffer buf, byte[] rgba, int width, int height, int format) {
        boolean alpha = format != DdsImage.FORMAT_DXT1;
        boolean dxt3 = format == DdsImage.FORMAT_DXT3;
        int blocksX = (width + 3) / 4;
        int blocksY = (height + 3) / 4;
        for (int by = 0; by < blocksY; by++) {
            for (int bx = 0; bx < blocksX; bx++) {
                if (alpha && !dxt3) {
                    decodeAlphaInterp(buf, rgba, width, height, bx, by);
                } else if (alpha) {
                    decodeAlpha4(buf, rgba, width, height, bx, by);
                }
                int c0 = buf.getShort() & 0xFFFF;
                int c1 = buf.getShort() & 0xFFFF;
                int bits = buf.getInt();
                int[] colors = new int[4];
                colors[0] = rgb565(c0);
                colors[1] = rgb565(c1);
                if (c0 > c1 || alpha) {
                    colors[2] = mix(colors[0], colors[1], 1, 3);
                    colors[3] = mix(colors[0], colors[1], 2, 3);
                } else {
                    colors[2] = mix(colors[0], colors[1], 1, 2);
                    colors[3] = 0x00000000;
                }
                for (int i = 0; i < 16; i++) {
                    int x = bx * 4 + (i & 3);
                    int y = by * 4 + (i >> 2);
                    if (x >= width || y >= height) {
                        continue;
                    }
                    int index = (bits >>> (i * 2)) & 3;
                    int o = (y * width + x) * 4;
                    int col = colors[index];
                    rgba[o] = (byte) (col >>> 16);
                    rgba[o + 1] = (byte) (col >>> 8);
                    rgba[o + 2] = (byte) col;
                    if (alpha) {
                        rgba[o + 3] = (byte) alphaAt(rgba, o);
                    } else {
                        rgba[o + 3] = (byte) (index == 3 && c0 <= c1 ? 0 : 255);
                    }
                }
            }
        }
    }

    // Alpha helpers stash decoded alpha into rgba[o+3] slots as they go.
    private static int alphaAt(byte[] rgba, int offset) {
        return rgba[offset + 3] & 0xFF;
    }

    private static void decodeAlpha4(ByteBuffer buf, byte[] rgba, int width, int height, int bx, int by) {
        long bits = 0;
        for (int i = 0; i < 8; i++) {
            bits |= (long) (buf.get() & 0xFF) << (i * 8);
        }
        for (int i = 0; i < 16; i++) {
            int x = bx * 4 + (i & 3);
            int y = by * 4 + (i >> 2);
            if (x >= width || y >= height) {
                continue;
            }
            int a = (int) ((bits >>> (i * 4)) & 0xF);
            rgba[(y * width + x) * 4 + 3] = (byte) (a * 17);
        }
    }

    private static void decodeAlphaInterp(ByteBuffer buf, byte[] rgba, int width, int height, int bx, int by) {
        int a0 = buf.get() & 0xFF;
        int a1 = buf.get() & 0xFF;
        int[] alphas = new int[8];
        alphas[0] = a0;
        alphas[1] = a1;
        if (a0 > a1) {
            for (int i = 1; i <= 6; i++) {
                alphas[1 + i] = ((7 - i) * a0 + i * a1) / 7;
            }
        } else {
            for (int i = 1; i <= 4; i++) {
                alphas[1 + i] = ((5 - i) * a0 + i * a1) / 5;
            }
            alphas[6] = 0;
            alphas[7] = 255;
        }
        long bits = 0;
        byte[] raw = new byte[6];
        buf.get(raw);
        for (int i = 0; i < 6; i++) {
            bits |= (long) (raw[i] & 0xFF) << (i * 8);
        }
        for (int i = 0; i < 16; i++) {
            int x = bx * 4 + (i & 3);
            int y = by * 4 + (i >> 2);
            if (x >= width || y >= height) {
                continue;
            }
            int index = (int) ((bits >>> (i * 3)) & 7);
            rgba[(y * width + x) * 4 + 3] = (byte) alphas[index];
        }
    }

    private static int rgb565(int c) {
        int r = (c >> 11) & 0x1F;
        int g = (c >> 5) & 0x3F;
        int b = c & 0x1F;
        return ((r * 255 / 31) << 16) | ((g * 255 / 63) << 8) | (b * 255 / 31);
    }

    private static int mix(int a, int b, int num, int den) {
        int r = (((a >> 16) & 0xFF) * (den - num) + ((b >> 16) & 0xFF) * num) / den;
        int g = (((a >> 8) & 0xFF) * (den - num) + ((b >> 8) & 0xFF) * num) / den;
        int bl = ((a & 0xFF) * (den - num) + (b & 0xFF) * num) / den;
        return (r << 16) | (g << 8) | bl;
    }
}
