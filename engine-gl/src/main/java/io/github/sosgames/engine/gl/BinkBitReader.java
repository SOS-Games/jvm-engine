package io.github.sosgames.engine.gl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Bink bitstream reader: bits are consumed LSB-first from
 * little-endian 32-bit words (MultimediaWiki "Bink Video":
 * bitstream is read LSB from 32-bit words). Reads past the end
 * yield zero bits, matching the tolerant readers in other ports.
 */
public final class BinkBitReader {
    private final byte[] data;
    private final int end;
    private int pos;
    private long bits;
    private int bitCount;

    public BinkBitReader(byte[] data, int offset, int length) {
        this.data = data;
        this.pos = offset;
        this.end = Math.min(data.length, offset + length);
    }

    public BinkBitReader(byte[] data) {
        this(data, 0, data.length);
    }

    /** Next {@code n} bits (0..32), LSB-first. */
    public int getBits(int n) {
        if (n == 0) {
            return 0;
        }
        while (bitCount < n) {
            int word = 0;
            if (pos + 4 <= end) {
                word = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(pos);
                pos += 4;
            } else if (pos < end) {
                for (int i = 0; i < end - pos; i++) {
                    word |= (data[pos + i] & 0xFF) << (8 * i);
                }
                pos = end;
            } else {
                break;
            }
            bits |= (word & 0xFFFFFFFFL) << bitCount;
            bitCount += 32;
        }
        int value = (int) (bits & ((n == 32) ? 0xFFFFFFFFL : (1L << n) - 1));
        bits >>>= n;
        bitCount -= n;
        return value;
    }

    /** Next single bit. */
    public int getBit() {
        return getBits(1);
    }

    /** Discard bits to the next 32-bit word boundary (plane starts align). */
    public void alignToWord() {
        int drop = bitCount % 32;
        if (drop != 0) {
            bits >>>= drop;
            bitCount -= drop;
        }
    }

    /** Bytes consumed so far, counting buffered bits as unread. */
    public int position() {
        return pos - bitCount / 8;
    }

    /** True when no bits remain in the buffer or the packet. */
    public boolean exhausted() {
        return bitCount == 0 && pos >= end;
    }

    /** Bits remaining (buffered plus unread packet bytes). */
    public int remainingBits() {
        return (end - pos) * 8 + bitCount;
    }
}
