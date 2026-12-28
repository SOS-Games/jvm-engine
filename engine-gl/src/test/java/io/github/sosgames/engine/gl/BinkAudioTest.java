package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bink audio block decoding: synthetic silent packets for both
 * variants (exact emitted lengths), plus an Assumptions-gated
 * real-file check. Point {@code -Dbink.test.file=<mw_intro.bik>}
 * (or env BINK_TEST_FILE) at a shipped Bink file and
 * {@code -Dbink.test.wav=<oracle.wav>} (or env BINK_TEST_WAV) at
 * the ffmpeg-decoded s16 WAV of its first seconds to compare PCM
 * sample for sample; without the WAV only decode sanity runs.
 */
class BinkAudioTest {

    /** LSB-first bit writer emitting little-endian 32-bit words. */
    private static final class BitWriter {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private long bits;
        private int count;

        void put(long value, int n) {
            bits |= value << count;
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

    private static final int[] CRIT = {
        100, 200, 300, 400, 510, 630, 770, 920, 1080, 1270, 1480, 1720, 2000, 2320, 2700, 3150,
        3700, 4400, 5300, 6400, 7700, 9500, 12000, 15500, 24500
    };

    private static int numBands(int sampleRateHalf) {
        int nb = 1;
        for (; nb < 25; nb++) {
            if (sampleRateHalf <= CRIT[nb - 1]) {
                break;
            }
        }
        return nb;
    }

    /** All-zero coefficient bytes for one channel block. */
    private static void putSilentChannel(BitWriter w, int frameLen, int bands) {
        w.put(0, 29); // get_float coeffs[0]
        w.put(0, 29); // get_float coeffs[1]
        w.put(0, bands * 8); // quantizer indices
        for (int i = 2; i < frameLen; i += 8) {
            w.put(0, 1); // short run
            w.put(0, 4); // width 0: skip
        }
    }

    @Test
    void silentRdftMonoBlock() {
        int frameLen = 1024; // 22050 Hz mono: 2^10
        BitWriter w = new BitWriter();
        w.put(0, 32); // decoded-size word
        putSilentChannel(w, frameLen, numBands(11025));
        BinkAudio audio = new BinkAudio(22050, 1, false, false, false);
        float[] pcm = audio.decodePacket(w.bytes());
        assertEquals(frameLen - frameLen / 16, pcm.length);
        for (float s : pcm) {
            assertEquals(0f, s, 0f);
        }
    }

    @Test
    void silentDctStereoBlock() {
        int frameLen = 2048; // 48000 Hz: 2^11 per channel
        int bands = numBands(24000);
        BitWriter w = new BitWriter();
        w.put(0, 32);
        w.put(0, 2); // DCT block leading skip
        putSilentChannel(w, frameLen, bands);
        putSilentChannel(w, frameLen, bands);
        BinkAudio audio = new BinkAudio(48000, 2, true, false, false);
        float[] pcm = audio.decodePacket(w.bytes());
        assertEquals((frameLen - frameLen / 16) * 2, pcm.length);
        for (float s : pcm) {
            assertEquals(0f, s, 0f);
        }
    }

    @Test
    void rejectsBadTrackAndPacket() {
        assertThrows(IllegalArgumentException.class,
            () -> new BinkAudio(44100, 3, true, false, false));
        BinkAudio audio = new BinkAudio(22050, 1, false, false, false);
        assertThrows(IllegalArgumentException.class, () -> audio.decodePacket(new byte[2]));
        assertThrows(IllegalArgumentException.class, () -> audio.decodePacket(null));
    }

    private static String setting(String prop, String env) {
        String v = System.getProperty(prop);
        if (v == null || v.isBlank()) {
            v = System.getenv(env);
        }
        return v == null || v.isBlank() ? null : v;
    }

    private static float[] readWav(Path path) throws Exception {
        byte[] all = Files.readAllBytes(path);
        int off = 12;
        while (off + 8 <= all.length) {
            String id = new String(all, off, 4, StandardCharsets.US_ASCII);
            int len = (all[off + 4] & 0xFF) | ((all[off + 5] & 0xFF) << 8)
                | ((all[off + 6] & 0xFF) << 16) | ((all[off + 7] & 0xFF) << 24);
            if (id.equals("data")) {
                float[] out = new float[len / 2];
                for (int i = 0; i < out.length; i++) {
                    int lo = all[off + 8 + 2 * i] & 0xFF;
                    int hi = all[off + 8 + 2 * i + 1];
                    out[i] = (short) (lo | (hi << 8)) / 32768f;
                }
                return out;
            }
            off += 8 + len + (len & 1);
        }
        throw new IllegalArgumentException("No data chunk in " + path);
    }

    @Test
    void realFileDecodesAndMatchesOracle() throws Exception {
        String file = setting("bink.test.file", "BINK_TEST_FILE");
        Assumptions.assumeTrue(file != null && Files.isRegularFile(Path.of(file)),
            "no Bink sample configured (bink.test.file / BINK_TEST_FILE)");
        byte[] data = Files.readAllBytes(Path.of(file));
        BinkHeader header = BinkHeader.parse(data, file);
        assertFalse(header.tracks().isEmpty(), "expected an audio track");
        BinkAudio audio = BinkAudio.fromData(data, header, 0);
        assertTrue(audio.sampleRate() == 44100 || audio.sampleRate() == 48000,
            "unexpected sample rate " + audio.sampleRate());

        long want = (long) audio.sampleRate() * 2 * audio.channels();
        float[] got = new float[0];
        for (int frame = 0; frame < header.frames() && got.length < want; frame++) {
            byte[] packet = BinkHeader.audioPacket(data, header, 0, frame);
            if (packet == null) {
                continue;
            }
            float[] decoded = audio.decodePacket(packet);
            float[] grown = new float[got.length + decoded.length];
            System.arraycopy(got, 0, grown, 0, got.length);
            System.arraycopy(decoded, 0, grown, got.length, decoded.length);
            got = grown;
        }
        assertTrue(got.length >= want, "decoded only " + got.length + " of " + want + " samples");
        double energy = 0;
        for (float s : got) {
            energy += (double) s * s;
        }
        assertTrue(energy > 0, "decoded two seconds of silence");

        String wav = setting("bink.test.wav", "BINK_TEST_WAV");
        Assumptions.assumeTrue(wav != null && Files.isRegularFile(Path.of(wav)),
            "no oracle WAV configured (bink.test.wav / BINK_TEST_WAV)");
        float[] ref = readWav(Path.of(wav));
        int n = (int) Math.min(want, Math.min(got.length, ref.length));
        double max = 0;
        double sq = 0;
        for (int i = 0; i < n; i++) {
            double diff = Math.abs(got[i] - ref[i]) * 32768.0;
            max = Math.max(max, diff);
            sq += diff * diff;
        }
        double rms = Math.sqrt(sq / n);
        assertTrue(max <= 2.0, "max PCM error " + max + " LSB exceeds 2 LSB");
        assertTrue(rms <= 0.6, "RMS PCM error " + rms + " LSB exceeds 0.6 LSB");
    }
}
