package io.github.sosgames.engine.gl;

/**
 * One Bink Huffman tree as read from a plane's bundle headers:
 * a 4-bit type picks one of the 16 predefined decode tables (in
 * {@link BinkTables}); type 0 is raw nibbles. The symbol order is
 * then coded in the stream, either by explicit selection (a flag
 * bit, a 3-bit out-of-order count, that many 4-bit symbols, then
 * the rest ascending) or by shuffling (a 2-bit depth, then
 * pair-merges up to that depth). Decoding accumulates bits
 * LSB-first into the table index until the entry's length matches.
 */
public final class BinkHuffman {
    private final byte[] table;
    private final int maxLength;
    private final int[] order;
    private final boolean raw;

    private BinkHuffman(byte[] table, int maxLength, int[] order, boolean raw) {
        this.table = table;
        this.maxLength = maxLength;
        this.order = order;
        this.raw = raw;
    }

    /** Raw-nibble tree (type 0): decode reads 4 bits directly. */
    public static BinkHuffman raw() {
        return new BinkHuffman(null, 4, identityOrder(), true);
    }

    private static int[] identityOrder() {
        int[] order = new int[16];
        for (int i = 0; i < 16; i++) {
            order[i] = i;
        }
        return order;
    }

    /** Read one tree (type + symbol order) from the stream. */
    public static BinkHuffman read(BinkBitReader reader) {
        int type = reader.getBits(4);
        if (type == 0) {
            return raw();
        }
        int[] order;
        if (reader.getBit() == 1) {
            int count = reader.getBits(3) + 1;
            order = new int[16];
            boolean[] listed = new boolean[16];
            int at = 0;
            for (int i = 0; i < count; i++) {
                int symbol = reader.getBits(4);
                if (at < 16) {
                    order[at++] = symbol;
                }
                listed[symbol] = true;
            }
            for (int s = 0; s < 16 && at < 16; s++) {
                if (!listed[s]) {
                    order[at++] = s;
                }
            }
        } else {
            int depth = reader.getBits(2);
            int[] symbols = identityOrder();
            int[] tmp = new int[16];
            for (int level = 0; level <= depth; level++) {
                int size = 1 << level;
                int skip = size * 2;
                for (int j = 0; j < 16; j += skip) {
                    merge(reader, tmp, j, symbols, j, symbols, j + size, size);
                }
                System.arraycopy(tmp, 0, symbols, 0, 16);
            }
            order = symbols;
        }
        return new BinkHuffman(BinkTables.huffmanTables()[type], BinkTables.huffmanMaxLengths()[type], order, false);
    }

    /** Interleaved merge of two halves, one stream bit per pick. */
    private static void merge(BinkBitReader reader, int[] dst, int dstAt,
                              int[] src1, int src1At, int[] src2, int src2At, int size) {
        int size1 = size;
        int size2 = size;
        int a = src1At;
        int b = src2At;
        int at = dstAt;
        while (size1 > 0 && size2 > 0) {
            if (reader.getBit() == 1) {
                dst[at++] = src2[b++];
                size2--;
            } else {
                dst[at++] = src1[a++];
                size1--;
            }
        }
        while (size1-- > 0) {
            dst[at++] = src1[a++];
        }
        while (size2-- > 0) {
            dst[at++] = src2[b++];
        }
    }

    /** Decode one symbol (0..15). */
    public int decode(BinkBitReader reader) {
        if (raw) {
            return reader.getBits(4);
        }
        int index = 0;
        for (int len = 1; len <= maxLength; len++) {
            index |= reader.getBit() << (len - 1);
            int entry = table[index] & 0xFF;
            if ((entry >>> 4) == len) {
                return order[entry & 0x0F];
            }
        }
        return 0;
    }
}
