package io.github.sosgames.engine.gl;

import java.util.Arrays;

/**
 * Bink audio block decoder, ported from FFmpeg's
 * libavcodec/binkaudio.c (LGPL 2.1; Copyright (c) 2007-2011
 * Peter Ross, Copyright (c) 2009 Daniel Verkamp) and the
 * DCT-III/RDFT codelets of libavutil/tx_template.c. This project
 * is GPLv3, so the LGPL terms are satisfied by keeping this
 * notice. Track variant selection follows FFmpeg's Bink demuxer
 * (libavformat/bink.c): flag 0x1000 selects the DCT variant
 * (otherwise RDFT), 0x2000 selects stereo. Version letters come
 * from the container tag the demuxer places in extradata:
 * version 'b' (BIKb) reads raw float coefficients and fixed
 * 16-coefficient runs; version 2 (tag starting '2') uses 7-bit
 * quantizer indices and sign-bit-after-value coefficients.
 * Decoded samples are floats nominally in [-1, 1], interleaved
 * by channel.
 */
public final class BinkAudio {
    private static final int MAX_CHANNELS = 2;
    private static final int[] RLE_LENGTH = {2, 3, 4, 5, 6, 8, 9, 10, 11, 12, 13, 14, 15, 16, 32, 64};
    private static final int[] WMA_CRITICAL_FREQS = {
        100, 200, 300, 400, 510, 630, 770, 920, 1080, 1270, 1480, 1720, 2000, 2320, 2700, 3150,
        3700, 4400, 5300, 6400, 7700, 9500, 12000, 15500, 24500
    };

    private final int sampleRate;
    private final int channels;
    private final boolean useDct;
    private final boolean versionB;
    private final boolean version2;
    private final int frameLen;
    private final int overlapLen;
    private final int numBands;
    private final int[] bands = new int[26];
    private final float[] quantTable = new float[96];
    private final float root;
    private final float[] coeffs;
    private final float[][] previous;
    private final float[] fftRe;
    private final float[] fftIm;
    private final float[] dctCos;
    private final float[] dctCsc;
    private boolean first = true;

    /**
     * Decoder for one track. {@code channels} comes from the
     * demuxer stereo flag (see {@link #fromData}); only mono and
     * stereo are supported, matching the shipped Bink files.
     */
    public BinkAudio(BinkHeader.AudioTrack track, boolean versionB, boolean version2) {
        this(track.sampleRate(), (track.flags() & 0x2000) != 0 ? 2 : 1,
            (track.flags() & 0x1000) != 0, versionB, version2);
    }

    public BinkAudio(int sampleRate, int channels, boolean useDct, boolean versionB, boolean version2) {
        if (sampleRate <= 0 || channels < 1 || channels > MAX_CHANNELS) {
            throw new IllegalArgumentException("Unsupported Bink audio track: rate="
                + sampleRate + " channels=" + channels);
        }
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.useDct = useDct;
        this.versionB = versionB;
        this.version2 = version2;
        int frameLenBits = sampleRate < 22050 ? 9 : sampleRate < 44100 ? 10 : 11;
        int effectiveRate = sampleRate;
        if (!useDct) {
            effectiveRate = sampleRate * channels;
            if (!versionB) {
                frameLenBits += Integer.numberOfTrailingZeros(channels);
            }
        }
        this.frameLen = 1 << frameLenBits;
        this.overlapLen = frameLen / 16;
        this.root = useDct
            ? (float) (frameLen / (Math.sqrt(frameLen) * 32768.0))
            : (float) (2.0 / (Math.sqrt(frameLen) * 32768.0));
        for (int i = 0; i < 96; i++) {
            quantTable[i] = (float) Math.exp(i * 0.15289164787221953823) * root;
        }
        int sampleRateHalf = (effectiveRate + 1) / 2;
        int nb = 1;
        for (; nb < 25; nb++) {
            if (sampleRateHalf <= WMA_CRITICAL_FREQS[nb - 1]) {
                break;
            }
        }
        this.numBands = nb;
        bands[0] = 2;
        for (int i = 1; i < nb; i++) {
            bands[i] = (WMA_CRITICAL_FREQS[i - 1] * frameLen / sampleRateHalf) & ~1;
        }
        bands[nb] = frameLen;
        this.coeffs = new float[frameLen + 2];
        this.previous = new float[useDct ? channels : 1][overlapLen];
        this.fftRe = new float[frameLen];
        this.fftIm = new float[frameLen];
        this.dctCos = new float[frameLen];
        this.dctCsc = new float[frameLen / 2];
        double freq = Math.PI / (2.0 * frameLen);
        for (int i = 0; i < frameLen; i++) {
            dctCos[i] = (float) Math.cos(i * freq);
        }
        for (int i = 0; i < frameLen / 2; i++) {
            dctCsc[i] = (float) (0.5 / Math.sin((2 * i + 1) * freq));
        }
    }

    /** Track decoder with version letters read from the container tag. */
    public static BinkAudio fromData(byte[] data, BinkHeader header, int trackIndex) {
        if (trackIndex < 0 || trackIndex >= header.tracks().size()) {
            throw new IllegalArgumentException("Bink audio track out of range: " + trackIndex);
        }
        boolean versionB = data != null && data.length >= 4 && data[3] == 'b';
        boolean version2 = data != null && data.length >= 1 && data[0] == '2';
        return new BinkAudio(header.tracks().get(trackIndex), versionB, version2);
    }

    public int sampleRate() {
        return sampleRate;
    }

    public int channels() {
        return channels;
    }

    public boolean useDct() {
        return useDct;
    }

    /** Transform length in samples (per channel; interleaved for RDFT). */
    public int frameLength() {
        return frameLen;
    }

    /** Emitted samples per channel from each decoded block. */
    public int samplesPerBlock() {
        return frameLen - overlapLen;
    }

    /** Flush seam for seek-by-restart: the next block skips overlap blending. */
    public void reset() {
        first = true;
    }

    /**
     * Decode one demuxer audio packet (decoded-size word plus
     * coefficient bytes; a packet may hold several blocks).
     * Returns interleaved float samples, {@code blocks *
     * samplesPerBlock() * channels} long.
     */
    public float[] decodePacket(byte[] packet) {
        if (packet == null || packet.length < 4) {
            throw new IllegalArgumentException("Bink audio packet is too small");
        }
        BinkBitReader reader = new BinkBitReader(packet);
        reader.getBits(32); // reported decoded size, skipped by the reference
        float[] out = new float[0];
        do {
            if (useDct) {
                reader.getBits(2);
                float[][] planar = new float[channels][];
                for (int ch = 0; ch < channels; ch++) {
                    parseCoeffs(reader);
                    coeffs[0] /= 0.5f;
                    planar[ch] = dctBlock();
                    blendOverlap(planar[ch], ch, channels);
                }
                for (int ch = 0; ch < channels; ch++) {
                    System.arraycopy(planar[ch], frameLen - overlapLen, previous[ch], 0, overlapLen);
                }
                float[] interleaved = new float[samplesPerBlock() * channels];
                for (int ch = 0; ch < channels; ch++) {
                    for (int i = 0; i < samplesPerBlock(); i++) {
                        interleaved[i * channels + ch] = planar[ch][i];
                    }
                }
                out = concat(out, interleaved);
            } else {
                parseCoeffs(reader);
                float[] block = rdftBlock();
                blendOverlap(block, 0, 1);
                System.arraycopy(block, frameLen - overlapLen, previous[0], 0, overlapLen);
                out = concat(out, Arrays.copyOf(block, samplesPerBlock()));
            }
            first = false;
            reader.alignToWord();
        } while (reader.remainingBits() > 0);
        return out;
    }

    private void blendOverlap(float[] out, int channel, int channelStride) {
        if (first) {
            return;
        }
        int count = overlapLen * (useDct ? channels : 1);
        int j = channel;
        float[] prev = useDct ? previous[channel] : previous[0];
        for (int i = 0; i < overlapLen; i++, j += channelStride) {
            out[i] = (prev[i] * (count - j) + out[i] * j) / count;
        }
    }

    private void parseCoeffs(BinkBitReader reader) {
        Arrays.fill(coeffs, 0f);
        int quantIdxSize = version2 ? 7 : 8;
        if (versionB) {
            if (reader.remainingBits() < 64) {
                throw new IllegalArgumentException("Truncated Bink audio block");
            }
            coeffs[0] = Float.intBitsToFloat(reader.getBits(32)) * root;
            coeffs[1] = Float.intBitsToFloat(reader.getBits(32)) * root;
        } else {
            if (reader.remainingBits() < 58) {
                throw new IllegalArgumentException("Truncated Bink audio block");
            }
            coeffs[0] = getFloat(reader) * root;
            coeffs[1] = getFloat(reader) * root;
        }
        if (reader.remainingBits() < numBands * quantIdxSize) {
            throw new IllegalArgumentException("Truncated Bink audio block");
        }
        float[] quant = new float[26];
        for (int i = 0; i < numBands; i++) {
            int value = reader.getBits(quantIdxSize);
            quant[i] = quantTable[Math.min(value, 95)];
        }
        int k = 0;
        float q = quant[0];
        int i = 2;
        while (i < frameLen) {
            int j;
            if (versionB) {
                j = i + 16;
            } else if (reader.getBit() == 1) {
                j = i + RLE_LENGTH[reader.getBits(4)] * 8;
            } else {
                j = i + 8;
            }
            j = Math.min(j, frameLen);
            int width = reader.getBits(4);
            if (width == 0) {
                i = j;
                while (bands[k] < i) {
                    q = quant[k++];
                }
            } else if (version2) {
                int start = i;
                for (int m = i; m < j; m++) {
                    coeffs[m] = reader.getBits(width);
                }
                while (i < j) {
                    if (bands[k] == i) {
                        q = quant[k++];
                    }
                    if (coeffs[i] > 0) {
                        coeffs[i] *= reader.getBit() == 1 ? -q : q;
                    }
                    i++;
                }
                if (i == start) {
                    i = j;
                }
            } else {
                while (i < j) {
                    if (bands[k] == i) {
                        q = quant[k++];
                    }
                    int coeff = reader.getBits(width);
                    if (coeff != 0) {
                        coeffs[i] = reader.getBit() == 1 ? -q * coeff : q * coeff;
                    } else {
                        coeffs[i] = 0f;
                    }
                    i++;
                }
            }
        }
    }

    private static float getFloat(BinkBitReader reader) {
        int power = reader.getBits(5);
        float f = Math.scalb((float) reader.getBits(23), power - 23);
        return reader.getBit() == 1 ? -f : f;
    }

    private static float[] concat(float[] a, float[] b) {
        if (a.length == 0) {
            return b;
        }
        float[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** RDFT synthesis: negate odd coefficients, move coefficient 1 to the Nyquist slot, inverse real FFT at scale 0.5. */
    private float[] rdftBlock() {
        for (int i = 2; i < frameLen; i += 2) {
            coeffs[i + 1] *= -1f;
        }
        coeffs[frameLen] = coeffs[1];
        coeffs[frameLen + 1] = 0f;
        coeffs[1] = 0f;
        float[] out = new float[frameLen];
        c2rInverse(coeffs, out, 0.5f);
        return out;
    }

    /** DCT-III synthesis following FFmpeg's ff_tx_dctIII decomposition. */
    private float[] dctBlock() {
        int n = frameLen;
        coeffs[n] = 2 * coeffs[n - 1];
        for (int i = n - 2; i >= 2; i -= 2) {
            float val1 = coeffs[i];
            float val2 = coeffs[i - 1] - coeffs[i + 1];
            float re = dctCos[n - i];
            float im = dctCos[i];
            coeffs[i + 1] = re * val1 - im * val2;
            coeffs[i] = re * val2 + im * val1;
        }
        float[] dst = new float[n];
        c2rInverse(coeffs, dst, 0.5f / n);
        float[] out = new float[n];
        for (int i = 0; i < n / 2; i++) {
            float in1 = dst[i];
            float in2 = dst[n - i - 1];
            float tmp1 = in1 + in2;
            float tmp2 = (in1 - in2) * dctCsc[i];
            out[i] = tmp1 + tmp2;
            out[n - i - 1] = tmp1 - tmp2;
        }
        return out;
    }

    /**
     * Complex-to-real inverse DFT: {@code packed} holds the
     * N/2+1 complex coefficients as re/im pairs; the output is
     * {@code scale} times the unnormalized sum with the
     * {@code e^{+2*pi*i*k*n/N}} kernel.
     */
    private void c2rInverse(float[] packed, float[] out, float scale) {
        int n = frameLen;
        for (int k = 0; k <= n / 2; k++) {
            fftRe[k] = packed[2 * k];
            fftIm[k] = -packed[2 * k + 1];
        }
        for (int k = 1; k < n / 2; k++) {
            fftRe[n - k] = packed[2 * k];
            fftIm[n - k] = packed[2 * k + 1];
        }
        fftForward(fftRe, fftIm, n);
        for (int i = 0; i < n; i++) {
            out[i] = scale * fftRe[i];
        }
    }

    /** Iterative radix-2 forward FFT (e^{-2*pi*i*k*n/N}), in place. */
    private static void fftForward(float[] re, float[] im, int n) {
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                float t = re[i];
                re[i] = re[j];
                re[j] = t;
                t = im[i];
                im[i] = im[j];
                im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double angle = -2.0 * Math.PI / len;
            float wRe = (float) Math.cos(angle);
            float wIm = (float) Math.sin(angle);
            int half = len / 2;
            for (int i = 0; i < n; i += len) {
                float curRe = 1f;
                float curIm = 0f;
                for (int j = 0; j < half; j++) {
                    int a = i + j;
                    int b = a + half;
                    float tRe = re[b] * curRe - im[b] * curIm;
                    float tIm = re[b] * curIm + im[b] * curRe;
                    re[b] = re[a] - tRe;
                    im[b] = im[a] - tIm;
                    re[a] += tRe;
                    im[a] += tIm;
                    float nextRe = curRe * wRe - curIm * wIm;
                    curIm = curRe * wIm + curIm * wRe;
                    curRe = nextRe;
                }
            }
        }
    }
}

