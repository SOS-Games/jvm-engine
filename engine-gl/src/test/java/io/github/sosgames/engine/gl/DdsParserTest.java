package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DdsParserTest {
    @Test
    void dxt1SlicesEveryMipLevel() {
        DdsImage image = DdsParser.parse(dds(8, 8, 3, 0x4, 0x31545844, 0, 32 + 8 + 8), "dxt1.dds");
        assertEquals(8, image.width);
        assertEquals(8, image.height);
        assertEquals(3, image.mipMapCount);
        assertTrue(image.compressed);
        assertEquals(DdsImage.FORMAT_DXT1, image.format);
        assertEquals(8, image.blockSize());
        assertEquals(3, image.levels.size());
        assertEquals(32, image.levels.get(0).remaining());
        assertEquals(8, image.levels.get(1).remaining());
        assertEquals(8, image.levels.get(2).remaining());
        assertEquals(48, image.bytes());
        assertTrue(image.levels.get(0).isDirect());
        // Level payloads keep their file order: level 1 starts with its fill byte.
        assertEquals(2, image.levels.get(1).get(0));
        assertTrue(image.usable());
    }

    @Test
    void dxt3AndDxt5UseSixteenByteBlocks() {
        DdsImage dxt3 = DdsParser.parse(dds(4, 4, 2, 0x4, 0x33545844, 0, 32), "dxt3.dds");
        assertEquals(DdsImage.FORMAT_DXT3, dxt3.format);
        assertEquals(16, dxt3.blockSize());
        assertEquals(16, dxt3.levels.get(0).remaining());
        assertEquals(16, dxt3.levels.get(1).remaining());

        DdsImage dxt5 = DdsParser.parse(dds(4, 4, 1, 0x4, 0x35545844, 0, 16), "dxt5.dds");
        assertEquals(DdsImage.FORMAT_DXT5, dxt5.format);
        assertEquals(16, dxt5.levels.get(0).remaining());
    }

    @Test
    void uncompressedSlicesByBitsPerPixel() {
        DdsImage image = DdsParser.parse(dds(4, 2, 2, 0x40, 0, 32, 32 + 8), "rgba.dds");
        assertFalse(image.compressed);
        assertEquals(0, image.format);
        assertEquals(4, image.bpp);
        assertEquals(32, image.levels.get(0).remaining());
        assertEquals(8, image.levels.get(1).remaining());
        assertEquals(40, image.bytes());
    }

    @Test
    void badFilesThrow() {
        byte[] badMagic = dds(4, 4, 1, 0x4, 0x31545844, 0, 8);
        badMagic[0] = 'X';
        assertThrows(IllegalArgumentException.class, () -> DdsParser.parse(badMagic, "bad.dds"));

        byte[] badSize = dds(4, 4, 1, 0x4, 0x31545844, 0, 8);
        ByteBuffer.wrap(badSize).order(ByteOrder.LITTLE_ENDIAN).putInt(4, 120);
        assertThrows(IllegalArgumentException.class, () -> DdsParser.parse(badSize, "bad.dds"));

        byte[] badFourCC = dds(4, 4, 1, 0x4, 0x32545844, 0, 8);
        assertThrows(IllegalArgumentException.class, () -> DdsParser.parse(badFourCC, "bad.dds"));

        byte[] truncated = dds(8, 8, 1, 0x4, 0x31545844, 0, 8);
        assertThrows(RuntimeException.class, () -> DdsParser.parse(truncated, "bad.dds"));
    }

    @Test
    void zeroWidthImageIsNotUsable() {
        DdsImage image = new DdsImage(0, 4, 1, false, 0, 4, 0, 0, 0, 0, java.util.List.of());
        assertFalse(image.usable());
    }

    /** Synthetic DDS: 128-byte header, then level payloads filled with 1, 2, 3... by level. */
    private static byte[] dds(int width, int height, int mips, int pfFlags, int fourCC, int rgbBits,
                              int dataBytes) {
        ByteBuffer buf = ByteBuffer.allocate(128 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(0x20534444);
        buf.putInt(124);
        buf.putInt(12 + 0x8); // flags (parser skips it)
        buf.putInt(height);
        buf.putInt(width);
        buf.putInt(width * 4); // pitch
        buf.putInt(0); // depth
        buf.putInt(mips);
        buf.position(76);
        buf.putInt(32); // pfSize
        buf.putInt(pfFlags);
        buf.putInt(fourCC);
        buf.putInt(rgbBits);
        buf.position(128);
        // Fill each level with its 1-based index so slicing order is visible.
        int[] sizes = levelSizes(width, height, mips, pfFlags, fourCC, rgbBits);
        int at = 128;
        for (int level = 0; level < sizes.length; level++) {
            for (int i = 0; i < sizes[level] && at + i < buf.capacity(); i++) {
                buf.put(at + i, (byte) (level + 1));
            }
            at += sizes[level];
        }
        return buf.array();
    }

    private static int[] levelSizes(int width, int height, int mips, int pfFlags, int fourCC, int rgbBits) {
        int[] sizes = new int[mips];
        int w = width;
        int h = height;
        for (int level = 0; level < mips; level++) {
            if ((pfFlags & 0x4) != 0) {
                int block = fourCC == 0x31545844 ? 8 : 16;
                sizes[level] = Math.max(1, (w + 3) / 4) * Math.max(1, (h + 3) / 4) * block;
            } else {
                sizes[level] = w * h * (rgbBits / 8);
            }
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        return sizes;
    }
}
