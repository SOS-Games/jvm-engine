package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Synthetic bitstream tests: reader cross-word reads, Huffman tree
 * descriptors (raw, explicit, shuffled), DC/block-type bundles, and
 * a hand-built minimal BIKi frame decoded end to end. */
class BinkSyntheticTest {

    /** LSB-first bit writer emitting little-endian 32-bit words. */
    private static final class BitWriter {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private long bits;
        private int count;

        void put(long value, int n) {
            bits |= (long) value << count;
            count += n;
            while (count >= 32) {
                int word = (int) bits;
                out.write(word);
                out.write(word >> 8);
                out.write(word >> 16);
                out.write(word >> 24);
                bits >>>= 32;
                count -= 32;
            }
        }

        byte[] bytes() {
            byte[] flushed = out.toByteArray();
            if (count == 0) {
                return flushed;
            }
            int word = (int) bits;
            byte[] all = new byte[flushed.length + 4];
            System.arraycopy(flushed, 0, all, 0, flushed.length);
            int at = flushed.length;
            all[at] = (byte) word;
            all[at + 1] = (byte) (word >> 8);
            all[at + 2] = (byte) (word >> 16);
            all[at + 3] = (byte) (word >> 24);
            return all;
        }
    }

    private static void putCode(BitWriter w, int treeType, int symbol) {
        w.put(BinkTables.TREE_BITS[treeType][symbol], BinkTables.TREE_LENS[treeType][symbol]);
    }

    @Test
    void bitReaderAcrossWordsAndAlign() {
        BitWriter w = new BitWriter();
        w.put(0x5, 4);
        w.put(0x12345, 17);
        w.put(0xFFFFFFFFL, 32);
        w.put(0x7, 3);
        BinkBitReader r = new BinkBitReader(w.bytes());
        assertEquals(0x5, r.getBits(4));
        assertEquals(0x12345, r.getBits(17));
        assertEquals(0xFFFFFFFF, r.getBits(32));
        assertEquals(0x7, r.getBits(3));
        assertEquals(0, r.getBits(9)); // past end reads zero
    }

    @Test
    void huffmanRawExplicitAndShuffleOrders() {
        // Raw tree 0: decode symbols through their table codes.
        BitWriter raw = new BitWriter();
        raw.put(0, 4);
        for (int s : new int[]{0, 1, 2, 15}) {
            putCode(raw, 0, s);
        }
        BinkHuffman rawTree = BinkHuffman.read(new BinkBitReader(raw.bytes()));
        BinkBitReader rawReader = new BinkBitReader(raw.bytes());
        rawReader.getBits(4);
        for (int s : new int[]{0, 1, 2, 15}) {
            assertEquals(s, rawTree.decode(rawReader));
        }

        // Explicit order: type 1, count-1 = 1 (two symbols: 3 then 5), tree 3.
        BitWriter explicit = new BitWriter();
        explicit.put(1, 4);
        explicit.put(1, 1);
        explicit.put(1, 3); // count = 2
        explicit.put(3, 4);
        explicit.put(5, 4);
        putCode(explicit, 3, 0); // order[0] = 3
        BinkBitReader explicitReader = new BinkBitReader(explicit.bytes());
        BinkHuffman explicitTree = BinkHuffman.read(explicitReader);
        assertEquals(3, explicitTree.decode(explicitReader));

        // Shuffle depth 0: pairwise merges; flip only pair (8,9) so order[9] = 8.
        BitWriter shuffle = new BitWriter();
        shuffle.put(2, 4);
        shuffle.put(0, 1);
        shuffle.put(0, 2); // depth 0
        for (int pair = 0; pair < 8; pair++) {
            shuffle.put(pair == 4 ? 1 : 0, 1);
        }
        putCode(shuffle, 2, 9); // tree 2 code for index 9; order[9] = 8
        BinkBitReader shuffleReader = new BinkBitReader(shuffle.bytes());
        BinkHuffman shuffleTree = BinkHuffman.read(shuffleReader);
        assertEquals(8, shuffleTree.decode(shuffleReader));
    }

    @Test
    void dcBundleDeltasAndDeadBundle() {
        BitWriter w = new BitWriter();
        w.put(3, 9); // count
        w.put(100, 11); // first unsigned DC
        w.put(2, 4); // group width
        w.put(1, 2);
        w.put(0, 1); // +1 -> 101
        w.put(3, 2);
        w.put(1, 1); // -3 -> 98
        BinkBundle dc = BinkBundle.dc(9, false, 64);
        dc.refill(new BinkBitReader(w.bytes()));
        assertEquals(100, dc.next());
        assertEquals(101, dc.next());
        assertEquals(98, dc.next());
        assertEquals(0, dc.next());

        BitWriter dead = new BitWriter();
        dead.put(0, 9);
        BinkBundle types = BinkBundle.blockTypes(BinkHuffman.raw(), 9, 64);
        types.refill(new BinkBitReader(dead.bytes()));
        assertEquals(0, types.next());
    }

    @Test
    void blockTypesFillBatch() {
        BitWriter w = new BitWriter();
        w.put(3, 9);
        w.put(1, 1); // fill
        w.put(7, 4);
        BinkBundle types = BinkBundle.blockTypes(BinkHuffman.raw(), 9, 64);
        types.refill(new BinkBitReader(w.bytes()));
        assertEquals(7, types.next());
        assertEquals(7, types.next());
        assertEquals(7, types.next());
    }

    /** One plane of reference-free skip blocks for a bw x bh plane. */
    private static byte[] skipPlane(int bw, int bh, int alignedW) {
        BitWriter w = new BitWriter();
        for (int t = 0; t < 23; t++) {
            w.put(0, 4); // raw trees
        }
        int rows = bh;
        for (int row = 0; row < rows; row++) {
            if (row == 0) {
                w.put(bw, BinkBundle.lenBitsFor(alignedW >> 3)); // types count (first row only)
                w.put(0, 1); // no fill
                for (int i = 0; i < bw; i++) {
                    w.put(0, 4); // symbol 0 = SKIP (raw tree)
                }
                w.put(0, BinkBundle.lenBitsFor(alignedW >> 4)); // sub dead
                w.put(0, BinkBundle.lenBitsFor(bw * 64)); // colours dead
                w.put(0, BinkBundle.lenBitsFor(bw << 3)); // patterns dead
                w.put(0, BinkBundle.lenBitsFor(alignedW >> 3)); // x dead
                w.put(0, BinkBundle.lenBitsFor(alignedW >> 3)); // y dead
                w.put(0, BinkBundle.lenBitsFor(alignedW >> 3)); // intra dead
                w.put(0, BinkBundle.lenBitsFor(alignedW >> 3)); // inter dead
                w.put(0, BinkBundle.lenBitsFor(bw * 48)); // runs dead
            } else {
                w.put(0, BinkBundle.lenBitsFor(alignedW >> 3)); // types now dead
            }
        }
        return w.bytes();
    }

    private static byte[] syntheticFile() {
        // 16x16, one frame, no audio tracks.
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(new byte[4], 0, 4); // luma plane size word (skipped)
        writeAll(packet, skipPlane(2, 2, 16)); // Y
        writeAll(packet, skipPlane(1, 1, 8)); // Cr (stream) -> cb slot
        writeAll(packet, skipPlane(1, 1, 8)); // Cb (stream) -> cr slot
        byte[] frameBytes = packet.toByteArray();

        int indexAt = BinkHeader.FIXED_BYTES;
        int firstFrame = indexAt + 8;
        int total = firstFrame + frameBytes.length;
        ByteBuffer buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("BIKi".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(total - 8);
        buf.putInt(1);
        buf.putInt(frameBytes.length);
        buf.putInt(1);
        buf.putInt(16);
        buf.putInt(16);
        buf.putInt(24);
        buf.putInt(1);
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(indexAt, firstFrame | 1);
        buf.putInt(indexAt + 4, total);
        buf.position(firstFrame);
        buf.put(frameBytes);
        return buf.array();
    }

    private static void writeAll(ByteArrayOutputStream out, byte[] bytes) {
        out.write(bytes, 0, bytes.length);
    }

    @Test
    void decoderSyntheticSkipFrame() {
        BinkDecoder decoder = new BinkDecoder(syntheticFile());
        assertTrue(decoder.decodeNext());
        BinkDecoder.Frame frame = decoder.frame();
        assertEquals(16, frame.width());
        assertEquals(256, frame.y().length);
        assertEquals(64, frame.cr().length); // chroma 8x8
        assertArrayEquals(new byte[256], frame.y());
        assertArrayEquals(new byte[64], frame.cb());
        assertArrayEquals(new byte[64], frame.cr());
        assertFalse(decoder.decodeNext());
    }
}
