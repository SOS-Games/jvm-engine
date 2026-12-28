package io.github.sosgames.engine.gl;

/**
 * A Bink bundle: a queued stream of values for one plane, refilled
 * in batches at block-row boundaries, following the reference
 * readers (FFmpeg libavcodec/bink.c, LGPL 2.1): a batch starts
 * with a count in the bundle's bit length (0 ends the bundle for
 * the plane), then per kind:
 * block types (fill bit, else symbols with 12..15 repeating the
 * last value 4/8/12/32 times), runs (fill bit, else plain symbols),
 * colours (contextual 8-bit: high nibble from one of 16 trees
 * picked by the previous colour's high nibble, low nibble from the
 * main tree; the repeat branch decodes one fresh colour), patterns
 * (nibble pairs), motion (signed symbols), and DC (first value in
 * full, then groups of up to 8 delta values with a 4-bit width).
 * Refills happen only when the queue is drained, exactly like the
 * reference cur_dec/cur_ptr pair.
 */
public final class BinkBundle {

    public enum Kind {
        BLOCK_TYPES, RUNS, COLOURS, PATTERNS, MOTION, DC
    }

    private static final int[] RUN_VALUES = {4, 8, 12, 32};

    private final Kind kind;
    private final BinkHuffman tree;
    private final BinkHuffman[] colourHighTrees;
    private final int lenBits;
    private final boolean signed;
    private final int dcBits;

    private final int[] buffer;
    private int writePos;
    private int readPos;
    private boolean dead;
    private int colourLastHigh;

    private BinkBundle(Kind kind, BinkHuffman tree, BinkHuffman[] colourHighTrees,
                       int lenBits, boolean signed, int dcBits, int capacity) {
        this.kind = kind;
        this.tree = tree;
        this.colourHighTrees = colourHighTrees;
        this.lenBits = lenBits;
        this.signed = signed;
        this.dcBits = dcBits;
        this.buffer = new int[Math.max(1, capacity)];
    }

    public static BinkBundle blockTypes(BinkHuffman tree, int lenBits, int capacity) {
        return new BinkBundle(Kind.BLOCK_TYPES, tree, null, lenBits, false, 0, capacity);
    }

    public static BinkBundle runs(BinkHuffman tree, int lenBits, int capacity) {
        return new BinkBundle(Kind.RUNS, tree, null, lenBits, false, 0, capacity);
    }

    /** Colours bundle: 16 high-nibble context trees (read first) plus the main tree. */
    public static BinkBundle colours(BinkHuffman mainTree, BinkHuffman[] highTrees, int lenBits, int capacity) {
        return new BinkBundle(Kind.COLOURS, mainTree, highTrees, lenBits, false, 0, capacity);
    }

    public static BinkBundle patterns(BinkHuffman tree, int lenBits, int capacity) {
        return new BinkBundle(Kind.PATTERNS, tree, null, lenBits, false, 0, capacity);
    }

    public static BinkBundle motion(BinkHuffman tree, int lenBits, int capacity) {
        return new BinkBundle(Kind.MOTION, tree, null, lenBits, true, 0, capacity);
    }

    /** DC bundle: 11 start bits; signed only for inter DC. */
    public static BinkBundle dc(int lenBits, boolean signed, int capacity) {
        return new BinkBundle(Kind.DC, null, null, lenBits, signed, 11, capacity);
    }

    /** Batch-count bit length: av_log2(capacity + 511) + 1. */
    public static int lenBitsFor(int planeCapacity) {
        int v = planeCapacity + 511;
        return 32 - Integer.numberOfLeadingZeros(v) - 1 + 1;
    }

    /**
     * Refill from the stream when the queue is drained. A zero
     * count ends the bundle for the plane (dead). Overruns throw.
     */
    public void refill(BinkBitReader reader) {
        if (dead || writePos > readPos) {
            return;
        }
        int count = reader.getBits(lenBits);
        if (count == 0) {
            dead = true;
            return;
        }
        if (writePos + count > buffer.length) {
            throw new IllegalArgumentException("Bink bundle overrun: " + kind);
        }
        switch (kind) {
            case BLOCK_TYPES -> readBlockTypes(reader, count);
            case RUNS -> readRuns(reader, count);
            case COLOURS -> readColours(reader, count);
            case PATTERNS -> readPatterns(reader, count);
            case MOTION -> readMotion(reader, count);
            case DC -> readDc(reader, count);
        }
    }

    /** Next queued value without consuming (0 once drained or dead). */
    public int peek() {
        return readPos < writePos ? buffer[readPos] : 0;
    }

    /** Next queued value (0 once drained or dead). */
    public int next() {
        return readPos < writePos ? buffer[readPos++] : 0;
    }

    private int signedMagnitude(BinkBitReader reader, int value) {
        if (value != 0 && reader.getBit() == 1) {
            return -value;
        }
        return value;
    }

    private void readBlockTypes(BinkBitReader reader, int count) {
        if (reader.getBit() == 1) {
            int v = reader.getBits(4);
            for (int i = 0; i < count; i++) {
                buffer[writePos++] = v;
            }
            return;
        }
        int last = 0;
        int target = writePos + count;
        while (writePos < target) {
            int v = tree.decode(reader);
            if (v < 12) {
                last = v;
                buffer[writePos++] = v;
            } else {
                int run = RUN_VALUES[v - 12];
                if (target - writePos < run) {
                    throw new IllegalArgumentException("Bink block-type run overrun");
                }
                for (int r = 0; r < run; r++) {
                    buffer[writePos++] = last;
                }
            }
        }
    }

    private void readRuns(BinkBitReader reader, int count) {
        if (reader.getBit() == 1) {
            int v = reader.getBits(4);
            for (int i = 0; i < count; i++) {
                buffer[writePos++] = v;
            }
            return;
        }
        for (int i = 0; i < count; i++) {
            buffer[writePos++] = tree.decode(reader);
        }
    }

    private int decodeColour(BinkBitReader reader) {
        colourLastHigh = colourHighTrees[colourLastHigh].decode(reader);
        int lo = tree.decode(reader);
        return (colourLastHigh << 4) | lo;
    }

    private void readColours(BinkBitReader reader, int count) {
        if (reader.getBit() == 1) {
            int v = decodeColour(reader);
            for (int i = 0; i < count; i++) {
                buffer[writePos++] = v;
            }
            return;
        }
        for (int i = 0; i < count; i++) {
            buffer[writePos++] = decodeColour(reader);
        }
    }

    private void readPatterns(BinkBitReader reader, int count) {
        for (int i = 0; i < count; i++) {
            int lo = tree.decode(reader);
            int hi = tree.decode(reader);
            buffer[writePos++] = lo | (hi << 4);
        }
    }

    private void readMotion(BinkBitReader reader, int count) {
        if (reader.getBit() == 1) {
            int v = signedMagnitude(reader, reader.getBits(4));
            for (int i = 0; i < count; i++) {
                buffer[writePos++] = v;
            }
            return;
        }
        for (int i = 0; i < count; i++) {
            buffer[writePos++] = signedMagnitude(reader, tree.decode(reader));
        }
    }

    private void readDc(BinkBitReader reader, int count) {
        int value;
        if (signed) {
            int mag = reader.getBits(dcBits - 1);
            value = mag == 0 ? 0 : signedMagnitude(reader, mag);
        } else {
            value = reader.getBits(dcBits);
        }
        buffer[writePos++] = value;
        int remaining = count - 1;
        while (remaining > 0) {
            int group = Math.min(remaining, 8);
            int bsize = reader.getBits(4);
            if (bsize == 0) {
                for (int j = 0; j < group; j++) {
                    buffer[writePos++] = value;
                }
            } else {
                for (int j = 0; j < group; j++) {
                    int delta = signedMagnitude(reader, reader.getBits(bsize));
                    value += delta;
                    if (value < -32768 || value > 32767) {
                        throw new IllegalArgumentException("Bink DC out of bounds: " + value);
                    }
                    buffer[writePos++] = value;
                }
            }
            remaining -= group;
        }
    }
}
