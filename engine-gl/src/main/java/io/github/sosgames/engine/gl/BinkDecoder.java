package io.github.sosgames.engine.gl;

/**
 * Bink (BIKi) video frame decoder, ported from FFmpeg's
 * libavcodec/bink.c and binkdsp.c (LGPL 2.1; Copyright (c) 2009
 * Konstantin Shishkov, Copyright (C) 2011 Peter Ross). This project
 * is GPLv3, so the LGPL terms are satisfied by keeping this notice.
 * Decodes YUV420 planes (plus alpha when flagged) into cropped
 * row-major arrays; corrupt packets fail soft (previous frame kept)
 * by returning false from {@link #decodeNext()}.
 */
public final class BinkDecoder {
    private static final int BLOCK_TYPES = 0;
    private static final int SUB_BLOCK_TYPES = 1;
    private static final int COLOURS = 2;
    private static final int PATTERN = 3;
    private static final int X_OFF = 4;
    private static final int Y_OFF = 5;
    private static final int INTRA_DC = 6;
    private static final int INTER_DC = 7;
    private static final int RUN = 8;

    /** One decoded frame: row-major planes at exact stream dimensions. */
    public record Frame(byte[] y, byte[] cb, byte[] cr, byte[] alpha, int width, int height) {
    }

    private final byte[] data;
    private final BinkHeader header;
    private int frameIndex = -1;
    private byte[][] current;
    private byte[][] previous;
    private Frame lastFrame;

    public BinkDecoder(byte[] data) {
        this.data = data;
        this.header = BinkHeader.parse(data, "bink");
        this.current = newPlanes();
        this.previous = newPlanes();
    }

    public BinkHeader header() {
        return header;
    }

    public int frameIndex() {
        return frameIndex;
    }

    /** Last successfully decoded frame, or null before the first. */
    public Frame frame() {
        return lastFrame;
    }

    private byte[][] newPlanes() {
        byte[][] planes = new byte[4][];
        planes[0] = new byte[planeStride(false) * planeRows(false)];
        planes[1] = new byte[planeStride(true) * planeRows(true)];
        planes[2] = new byte[planeStride(true) * planeRows(true)];
        planes[3] = header.videoFlags() != 0 && (header.videoFlags() & 0x100000) != 0
            ? new byte[planeStride(false) * planeRows(false)] : null;
        return planes;
    }

    private int planeBlocksW(boolean chroma) {
        return chroma ? (header.width() + 15) >> 4 : (header.width() + 7) >> 3;
    }

    private int planeBlocksH(boolean chroma) {
        return chroma ? (header.height() + 15) >> 4 : (header.height() + 7) >> 3;
    }

    private int planeStride(boolean chroma) {
        return planeBlocksW(chroma) * 8;
    }

    private int planeRows(boolean chroma) {
        return planeBlocksH(chroma) * 8;
    }

    private int planeWidth(boolean chroma) {
        return chroma ? header.width() >> 1 : header.width();
    }

    private int planeHeight(boolean chroma) {
        return chroma ? header.height() >> 1 : header.height();
    }

    /** Decode the next frame; false at stream end or on corrupt data (frame kept). */
    public boolean decodeNext() {
        int next = frameIndex + 1;
        if (next >= header.frames()) {
            return false;
        }
        try {
            byte[] packet = BinkHeader.videoPacket(data, header, next);
            BinkBitReader reader = new BinkBitReader(packet);
            boolean alpha = current[3] != null;
            if (alpha) {
                reader.getBits(32);
                decodePlane(reader, 3, false);
            }
            reader.getBits(32); // luma plane size word (version i)
            for (int plane = 0; plane < 3; plane++) {
                // Stream order Y, Cr, Cb for version >= h (swap_planes).
                int target = plane == 0 ? 0 : (plane == 1 ? 2 : 1);
                decodePlane(reader, target, plane != 0);
                if (reader.exhausted()) {
                    break;
                }
            }
        } catch (RuntimeException e) {
            if (Boolean.getBoolean("bink.debug")) {
                e.printStackTrace();
            }
            return false;
        }
        frameIndex = next;
        byte[][] oldPrevious = previous;
        previous = current;
        current = oldPrevious;
        lastFrame = cropFrame();
        return true;
    }

    private Frame cropFrame() {
        // Called after the buffers swap: the just-decoded planes are in previous.
        return new Frame(
            crop(previous[0], false),
            crop(previous[1], true),
            crop(previous[2], true),
            previous[3] == null ? null : crop(previous[3], false),
            header.width(), header.height());
    }

    private byte[] crop(byte[] plane, boolean chroma) {
        int w = planeWidth(chroma);
        int h = planeHeight(chroma);
        int stride = planeStride(chroma);
        byte[] out = new byte[w * h];
        for (int y = 0; y < h; y++) {
            System.arraycopy(plane, y * stride, out, y * w, w);
        }
        return out;
    }

    private void decodePlane(BinkBitReader reader, int planeIdx, boolean chroma) {
        int bw = planeBlocksW(chroma);
        int bh = planeBlocksH(chroma);
        int width = planeWidth(chroma);
        int stride = planeStride(chroma);
        byte[] dst0 = current[planeIdx];
        byte[] prev0 = previous[planeIdx] != null ? previous[planeIdx] : dst0;

        int alignedW = Math.max(width, 8);
        alignedW = (alignedW + 7) & ~7;
        int blocks = bw * bh;
        int capacity = Math.max(1, blocks * 64);

        BinkBundle[] bundles = new BinkBundle[9];
        bundles[BLOCK_TYPES] = BinkBundle.blockTypes(BinkHuffman.read(reader),
            BinkBundle.lenBitsFor(alignedW >> 3), capacity);
        bundles[SUB_BLOCK_TYPES] = BinkBundle.blockTypes(BinkHuffman.read(reader),
            BinkBundle.lenBitsFor(alignedW >> 4), capacity);
        BinkHuffman[] colourHigh = new BinkHuffman[16];
        for (int i = 0; i < 16; i++) {
            colourHigh[i] = BinkHuffman.read(reader);
        }
        bundles[COLOURS] = BinkBundle.colours(BinkHuffman.read(reader), colourHigh,
            BinkBundle.lenBitsFor(bw * 64), capacity);
        bundles[PATTERN] = BinkBundle.patterns(BinkHuffman.read(reader),
            BinkBundle.lenBitsFor(bw << 3), capacity);
        bundles[X_OFF] = BinkBundle.motion(BinkHuffman.read(reader),
            BinkBundle.lenBitsFor(alignedW >> 3), capacity);
        bundles[Y_OFF] = BinkBundle.motion(BinkHuffman.read(reader),
            BinkBundle.lenBitsFor(alignedW >> 3), capacity);
        bundles[INTRA_DC] = BinkBundle.dc(BinkBundle.lenBitsFor(alignedW >> 3), false, capacity);
        bundles[INTER_DC] = BinkBundle.dc(BinkBundle.lenBitsFor(alignedW >> 3), true, capacity);
        bundles[RUN] = BinkBundle.runs(BinkHuffman.read(reader),
            BinkBundle.lenBitsFor(bw * 48), capacity);

        int[] coordmap = new int[64];
        for (int i = 0; i < 64; i++) {
            coordmap[i] = (i & 7) + (i >> 3) * stride;
        }
        byte[] ublock = new byte[64];
        int[] dctblock = new int[64];
        int[] coefIdx = new int[64];
        int16BlockHolder residue = new int16BlockHolder();

        for (int by = 0; by < bh; by++) {
            bundles[BLOCK_TYPES].refill(reader);
            bundles[SUB_BLOCK_TYPES].refill(reader);
            bundles[COLOURS].refill(reader);
            bundles[PATTERN].refill(reader);
            bundles[X_OFF].refill(reader);
            bundles[Y_OFF].refill(reader);
            bundles[INTRA_DC].refill(reader);
            bundles[INTER_DC].refill(reader);
            bundles[RUN].refill(reader);

            int bx = 0;
            while (bx < bw) {
                int blk = bundles[BLOCK_TYPES].next();
                int dstAt = (by * 8) * stride + bx * 8;
                if (((by & 1) != 0 || (bx & 1) != 0) && blk == 1) {
                    bx += 2;
                    continue;
                }
                switch (blk) {
                    case 0 -> copyBlock(dst0, dstAt, prev0, dstAt, stride);
                    case 1 -> {
                        int sub = bundles[SUB_BLOCK_TYPES].next();
                        boolean filled16 = false;
                        switch (sub) {
                            case 3 -> decodeRun(reader, bundles, ublock, null, 8, stride, dstAt);
                            case 5 -> {
                                java.util.Arrays.fill(dctblock, 0);
                                dctblock[0] = bundles[INTRA_DC].next();
                                int quantIdx = readDctCoeffs(reader, dctblock, coefIdx);
                                unquantize(dctblock, BinkTables.INTRA_QUANT[quantIdx], coefIdx, coefCount(coefIdx));
                                idctPut(ublock, 0, 8, dctblock);
                            }
                            case 6 -> {
                                int v = bundles[COLOURS].next();
                                fillBlock(dst0, dstAt, stride, 16, v);
                                filled16 = true;
                            }
                            case 8 -> decodePattern(bundles, ublock, 8, 0);
                            case 9 -> {
                                for (int i = 0; i < 64; i++) {
                                    ublock[i] = (byte) bundles[COLOURS].next();
                                }
                            }
                            default -> throw new IllegalArgumentException("Bad scaled block type " + sub);
                        }
                        if (!filled16) {
                            scaleBlock(ublock, dst0, dstAt, stride);
                        }
                        bx += 2;
                    }
                    case 2 -> motionCopy(bundles, dst0, dstAt, prev0, bx * 8, by * 8, stride);
                    case 3 -> decodeRun(reader, bundles, null, dst0, stride, stride, dstAt);
                    case 4 -> {
                        motionCopy(bundles, dst0, dstAt, prev0, bx * 8, by * 8, stride);
                        java.util.Arrays.fill(residue.block, 0);
                        int masks = reader.getBits(7);
                        readResidue(reader, residue.block, masks);
                        addPixels8(dst0, dstAt, stride, residue.block);
                    }
                    case 5 -> {
                        java.util.Arrays.fill(dctblock, 0);
                        dctblock[0] = bundles[INTRA_DC].next();
                        int quantIdx = readDctCoeffs(reader, dctblock, coefIdx);
                        unquantize(dctblock, BinkTables.INTRA_QUANT[quantIdx], coefIdx, coefCount(coefIdx));
                        idctPut(dst0, dstAt, stride, dctblock);
                    }
                    case 6 -> fillBlock(dst0, dstAt, stride, 8, bundles[COLOURS].next());
                    case 7 -> {
                        motionCopy(bundles, dst0, dstAt, prev0, bx * 8, by * 8, stride);
                        java.util.Arrays.fill(dctblock, 0);
                        dctblock[0] = bundles[INTER_DC].next();
                        int quantIdx = readDctCoeffs(reader, dctblock, coefIdx);
                        unquantize(dctblock, BinkTables.INTER_QUANT[quantIdx], coefIdx, coefCount(coefIdx));
                        idctAdd(dst0, dstAt, stride, dctblock);
                    }
                    case 8 -> decodePattern(bundles, dst0, stride, dstAt);
                    case 9 -> {
                        for (int row = 0; row < 8; row++) {
                            for (int col = 0; col < 8; col++) {
                                dst0[dstAt + row * stride + col] = (byte) bundles[COLOURS].next();
                            }
                        }
                    }
                    default -> throw new IllegalArgumentException("Bad block type " + blk);
                }
                if (blk != 1) {
                    bx += 1;
                }
            }
        }
        reader.alignToWord();
    }

    /** coefCount tracked alongside coefIdx writes (last entry index+1). */
    private int coefCount(int[] coefIdx) {
        return lastCoefCount;
    }

    private int lastCoefCount;

    private static final class int16BlockHolder {
        final int[] block = new int[64];
    }

    private void copyBlock(byte[] dst, int dstAt, byte[] src, int srcAt, int stride) {
        for (int row = 0; row < 8; row++) {
            System.arraycopy(src, srcAt + row * stride, dst, dstAt + row * stride, 8);
        }
    }

    private void motionCopy(BinkBundle[] bundles, byte[] dst, int dstAt, byte[] prev,
                            int blockX, int blockY, int stride) {
        int xoff = bundles[X_OFF].next();
        int yoff = bundles[Y_OFF].next();
        int sx = blockX + xoff;
        int sy = blockY + yoff;
        int rows = prev.length / stride;
        for (int row = 0; row < 8; row++) {
            int yy = Math.max(0, Math.min(rows - 1, sy + row));
            for (int col = 0; col < 8; col++) {
                int xx = Math.max(0, Math.min(stride - 1, sx + col));
                dst[dstAt + row * stride + col] = prev[yy * stride + xx];
            }
        }
    }

    private void fillBlock(byte[] dst, int dstAt, int stride, int size, int v) {
        for (int row = 0; row < size; row++) {
            java.util.Arrays.fill(dst, dstAt + row * stride, dstAt + row * stride + size, (byte) v);
        }
    }

    private void decodePattern(BinkBundle[] bundles, byte[] dst, int stride, int dstAt) {
        int c0 = bundles[COLOURS].next();
        int c1 = bundles[COLOURS].next();
        for (int row = 0; row < 8; row++) {
            int v = bundles[PATTERN].next();
            for (int col = 0; col < 8; col++, v >>= 1) {
                dst[dstAt + row * stride + col] = (byte) ((v & 1) != 0 ? c1 : c0);
            }
        }
    }

    /**
     * Run fill. When ublock is null writes into the plane through
     * the pattern scan order with coordmap offsets; otherwise into
     * the linear 8x8 block. The two paths share the run/colour
     * consumption order of the reference.
     */
    private void decodeRun(BinkBitReader reader, BinkBundle[] bundles, byte[] ublock,
                           byte[] plane, int stride, int unused, int dstAt) {
        byte[] pattern = BinkTables.RUN_PATTERNS[reader.getBits(4)];
        int i = 0;
        int scanAt = 0;
        do {
            int run = bundles[RUN].next() + 1;
            i += run;
            if (i > 64) {
                throw new IllegalArgumentException("Bink run overrun");
            }
            if (reader.getBit() == 1) {
                int v = bundles[COLOURS].next();
                for (int j = 0; j < run; j++) {
                    putScanPixel(ublock, plane, stride, dstAt, pattern[scanAt++], v);
                }
            } else {
                for (int j = 0; j < run; j++) {
                    putScanPixel(ublock, plane, stride, dstAt, pattern[scanAt++], bundles[COLOURS].next());
                }
            }
        } while (i < 63);
        if (i == 63) {
            putScanPixel(ublock, plane, stride, dstAt, pattern[scanAt], bundles[COLOURS].next());
        }
    }

    private void putScanPixel(byte[] ublock, byte[] plane, int stride, int dstAt, int scanIndex, int v) {
        if (ublock != null) {
            ublock[scanIndex] = (byte) v;
        } else {
            plane[dstAt + (scanIndex & 7) + (scanIndex >> 3) * stride] = (byte) v;
        }
    }

    private void scaleBlock(byte[] src, byte[] dst, int dstAt, int stride) {
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                byte v = src[row * 8 + col];
                dst[dstAt + (row * 2) * stride + col * 2] = v;
                dst[dstAt + (row * 2) * stride + col * 2 + 1] = v;
                dst[dstAt + (row * 2 + 1) * stride + col * 2] = v;
                dst[dstAt + (row * 2 + 1) * stride + col * 2 + 1] = v;
            }
        }
    }

    private void addPixels8(byte[] dst, int dstAt, int stride, int[] block) {
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int at = dstAt + row * stride + col;
                dst[at] = (byte) (dst[at] + block[row * 8 + col]);
            }
        }
    }

    /** Coefficient reader (read_dct_coeffs); returns the quantizer index. */
    private int readDctCoeffs(BinkBitReader reader, int[] block, int[] coefIdx) {
        int[] coefList = new int[128];
        int[] modeList = new int[128];
        int listStart = 64;
        int listEnd = 64;
        coefList[listEnd] = 4; modeList[listEnd++] = 0;
        coefList[listEnd] = 24; modeList[listEnd++] = 0;
        coefList[listEnd] = 44; modeList[listEnd++] = 0;
        coefList[listEnd] = 1; modeList[listEnd++] = 3;
        coefList[listEnd] = 2; modeList[listEnd++] = 3;
        coefList[listEnd] = 3; modeList[listEnd++] = 3;
        int coefCount = 0;
        for (int bits = reader.getBits(4) - 1; bits >= 0; bits--) {
            int listPos = listStart;
            while (listPos < listEnd) {
                if ((modeList[listPos] | coefList[listPos]) == 0 || reader.getBit() == 0) {
                    listPos++;
                    continue;
                }
                int ccoef = coefList[listPos];
                int mode = modeList[listPos];
                switch (mode) {
                    case 0 -> {
                        coefList[listPos] = ccoef + 4;
                        modeList[listPos] = 1;
                        for (int i = 0; i < 4; i++, ccoef++) {
                            if (reader.getBit() == 1) {
                                coefList[--listStart] = ccoef;
                                modeList[listStart] = 3;
                            } else {
                                block[BinkTables.SCAN_ORDER[ccoef]] = coeffValue(reader, bits);
                                coefIdx[coefCount++] = ccoef;
                            }
                        }
                    }
                    case 2 -> {
                        coefList[listPos] = 0;
                        modeList[listPos++] = 0;
                        for (int i = 0; i < 4; i++, ccoef++) {
                            if (reader.getBit() == 1) {
                                coefList[--listStart] = ccoef;
                                modeList[listStart] = 3;
                            } else {
                                block[BinkTables.SCAN_ORDER[ccoef]] = coeffValue(reader, bits);
                                coefIdx[coefCount++] = ccoef;
                            }
                        }
                    }
                    case 1 -> {
                        modeList[listPos] = 2;
                        for (int i = 0; i < 3; i++) {
                            ccoef += 4;
                            coefList[listEnd] = ccoef;
                            modeList[listEnd++] = 2;
                        }
                    }
                    case 3 -> {
                        block[BinkTables.SCAN_ORDER[ccoef]] = coeffValue(reader, bits);
                        coefIdx[coefCount++] = ccoef;
                        coefList[listPos] = 0;
                        modeList[listPos++] = 0;
                    }
                    default -> throw new IllegalArgumentException("Bad coeff mode " + mode);
                }
            }
        }
        lastCoefCount = coefCount;
        return reader.getBits(4);
    }

    private int coeffValue(BinkBitReader reader, int bits) {
        if (bits == 0) {
            return 1 - (reader.getBit() << 1);
        }
        int t = reader.getBits(bits) | (1 << bits);
        int sign = -reader.getBit();
        return (t ^ sign) - sign;
    }

    private void unquantize(int[] block, int[] quant, int[] coefIdx, int coefCount) {
        block[0] = (block[0] * quant[0]) >> 11;
        for (int i = 0; i < coefCount; i++) {
            int idx = coefIdx[i];
            int at = BinkTables.SCAN_ORDER[idx];
            block[at] = (block[at] * quant[idx]) >> 11;
        }
    }

    private void readResidue(BinkBitReader reader, int[] block, int masksCount) {
        int[] coefList = new int[128];
        int[] modeList = new int[128];
        int listStart = 64;
        int listEnd = 64;
        int[] nzCoeff = new int[64];
        int nzCount = 0;
        coefList[listEnd] = 4; modeList[listEnd++] = 0;
        coefList[listEnd] = 24; modeList[listEnd++] = 0;
        coefList[listEnd] = 44; modeList[listEnd++] = 0;
        coefList[listEnd] = 0; modeList[listEnd++] = 2;
        for (int mask = 1 << reader.getBits(3); mask != 0; mask >>= 1) {
            for (int i = 0; i < nzCount; i++) {
                if (reader.getBit() == 0) {
                    continue;
                }
                int at = nzCoeff[i];
                block[at] += block[at] < 0 ? -mask : mask;
                if (--masksCount < 0) {
                    return;
                }
            }
            int listPos = listStart;
            while (listPos < listEnd) {
                if ((coefList[listPos] | modeList[listPos]) == 0 || reader.getBit() == 0) {
                    listPos++;
                    continue;
                }
                int ccoef = coefList[listPos];
                int mode = modeList[listPos];
                switch (mode) {
                    case 0 -> {
                        coefList[listPos] = ccoef + 4;
                        modeList[listPos] = 1;
                        int[] r = residueFour(reader, block, nzCoeff, nzCount, ccoef, mask, masksCount, coefList, modeList, listStart);
                        nzCount = r[0];
                        if (r[1] < 0) {
                            return;
                        }
                        masksCount = r[1];
                        listStart = r[2];
                    }
                    case 2 -> {
                        coefList[listPos] = 0;
                        modeList[listPos++] = 0;
                        int[] r = residueFour(reader, block, nzCoeff, nzCount, ccoef, mask, masksCount, coefList, modeList, listStart);
                        nzCount = r[0];
                        if (r[1] < 0) {
                            return;
                        }
                        masksCount = r[1];
                        listStart = r[2];
                    }
                    case 1 -> {
                        modeList[listPos] = 2;
                        for (int i = 0; i < 3; i++) {
                            ccoef += 4;
                            coefList[listEnd] = ccoef;
                            modeList[listEnd++] = 2;
                        }
                    }
                    case 3 -> {
                        int at = BinkTables.SCAN_ORDER[ccoef];
                        nzCoeff[nzCount++] = at;
                        int sign = -reader.getBit();
                        block[at] = (mask ^ sign) - sign;
                        coefList[listPos] = 0;
                        modeList[listPos++] = 0;
                        if (--masksCount < 0) {
                            return;
                        }
                    }
                    default -> throw new IllegalArgumentException("Bad residue mode " + mode);
                }
            }
        }
    }

    /** Four-coefficient step shared by modes 0/2 in residue reading. */
    private int[] residueFour(BinkBitReader reader, int[] block, int[] nzCoeff, int nzCount,
                              int ccoef, int mask, int masksCount,
                              int[] coefList, int[] modeList, int listStart) {
        for (int i = 0; i < 4; i++, ccoef++) {
            if (reader.getBit() == 1) {
                coefList[--listStart] = ccoef;
                modeList[listStart] = 3;
            } else {
                int at = BinkTables.SCAN_ORDER[ccoef];
                nzCoeff[nzCount++] = at;
                int sign = -reader.getBit();
                block[at] = (mask ^ sign) - sign;
                if (--masksCount < 0) {
                    return new int[]{nzCount, masksCount, listStart};
                }
            }
        }
        return new int[]{nzCount, masksCount, listStart};
    }

    // ---- IDCT (binkdsp.c) ----

    private static final int A1 = 2896;
    private static final int A2 = 2217;
    private static final int A3 = 3784;
    private static final int A4 = -5352;

    private static int mul(int x, int y) {
        return (x * y) >> 11;
    }

    /** One 8-point transform over strided src/dst rows or columns. */
    private static void idctTransform(int[] src, int srcAt, int srcStride,
                                      int[] dst, int dstAt, int dstStride, boolean rowMunge) {
        int s0 = src[srcAt];
        int s1 = src[srcAt + srcStride];
        int s2 = src[srcAt + 2 * srcStride];
        int s3 = src[srcAt + 3 * srcStride];
        int s4 = src[srcAt + 4 * srcStride];
        int s5 = src[srcAt + 5 * srcStride];
        int s6 = src[srcAt + 6 * srcStride];
        int s7 = src[srcAt + 7 * srcStride];
        int a0 = s0 + s4;
        int a1 = s0 - s4;
        int a2 = s2 + s6;
        int a3 = mul(A1, s2 - s6);
        int a4 = s5 + s3;
        int a5 = s5 - s3;
        int a6 = s1 + s7;
        int a7 = s1 - s7;
        int b0 = a4 + a6;
        int b1 = mul(A3, a5 + a7);
        int b2 = mul(A4, a5) - b0 + b1;
        int b3 = mul(A1, a6 - a4) - b2;
        int b4 = mul(A2, a7) + b3 - b1;
        int d0 = a0 + a2 + b0;
        int d1 = a1 + a3 - a2 + b2;
        int d2 = a1 - a3 + a2 + b3;
        int d3 = a0 - a2 - b4;
        int d4 = a0 - a2 + b4;
        int d5 = a1 - a3 + a2 - b3;
        int d6 = a1 + a3 - a2 - b2;
        int d7 = a0 + a2 - b0;
        if (rowMunge) {
            d0 = (d0 + 0x7F) >> 8;
            d1 = (d1 + 0x7F) >> 8;
            d2 = (d2 + 0x7F) >> 8;
            d3 = (d3 + 0x7F) >> 8;
            d4 = (d4 + 0x7F) >> 8;
            d5 = (d5 + 0x7F) >> 8;
            d6 = (d6 + 0x7F) >> 8;
            d7 = (d7 + 0x7F) >> 8;
        }
        dst[dstAt] = d0;
        dst[dstAt + dstStride] = d1;
        dst[dstAt + 2 * dstStride] = d2;
        dst[dstAt + 3 * dstStride] = d3;
        dst[dstAt + 4 * dstStride] = d4;
        dst[dstAt + 5 * dstStride] = d5;
        dst[dstAt + 6 * dstStride] = d6;
        dst[dstAt + 7 * dstStride] = d7;
    }

    private void idctPut(byte[] dst, int dstAt, int stride, int[] block) {
        int[] temp = new int[64];
        for (int i = 0; i < 8; i++) {
            if ((block[i + 8] | block[i + 16] | block[i + 24] | block[i + 32]
                    | block[i + 40] | block[i + 48] | block[i + 56]) == 0) {
                for (int r = 0; r < 8; r++) {
                    temp[r * 8 + i] = block[i];
                }
            } else {
                idctTransform(block, i, 8, temp, i, 8, false);
            }
        }
        int[] row = new int[8];
        for (int i = 0; i < 8; i++) {
            idctTransform(temp, i * 8, 1, row, 0, 1, true);
            for (int j = 0; j < 8; j++) {
                dst[dstAt + i * stride + j] = (byte) row[j];
            }
        }
    }

    private void idctAdd(byte[] dst, int dstAt, int stride, int[] block) {
        int[] temp = new int[64];
        for (int i = 0; i < 8; i++) {
            if ((block[i + 8] | block[i + 16] | block[i + 24] | block[i + 32]
                    | block[i + 40] | block[i + 48] | block[i + 56]) == 0) {
                for (int r = 0; r < 8; r++) {
                    temp[r * 8 + i] = block[i];
                }
            } else {
                idctTransform(block, i, 8, temp, i, 8, false);
            }
        }
        int[] row = new int[8];
        for (int i = 0; i < 8; i++) {
            idctTransform(temp, i * 8, 1, row, 0, 1, true);
            for (int j = 0; j < 8; j++) {
                int at = dstAt + i * stride + j;
                dst[at] = (byte) (dst[at] + row[j]);
            }
        }
    }
}
