package io.github.sosgames.engine.gl;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bink header/layout fields at the offsets ffprobe confirms on shipped files. */
class BinkHeaderTest {

    /** Header + track rows + (frames+1) offsets + frame bytes, per the layout table. */
    private static byte[] file(int frames, int width, int height, int fpsNum, int fpsDen,
                               int videoFlags, int audioTracks, byte[][] framePackets) {
        int indexAt = BinkHeader.FIXED_BYTES + audioTracks * 12;
        int firstFrame = indexAt + (frames + 1) * 4;
        int total = firstFrame;
        for (byte[] p : framePackets) {
            total += p.length;
        }
        ByteBuffer buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("BIKi".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(total - 8);
        buf.putInt(frames);
        buf.putInt(145740);
        buf.putInt(frames);
        buf.putInt(width);
        buf.putInt(height);
        buf.putInt(fpsNum);
        buf.putInt(fpsDen);
        buf.putInt(videoFlags);
        buf.putInt(audioTracks);
        for (int t = 0; t < audioTracks; t++) {
            buf.putInt(1000 + t);
            buf.putShort((short) 44100);
            buf.putShort((short) 0x6000);
            buf.putInt(0x1234 + t);
        }
        int at = firstFrame;
        for (int i = 0; i <= frames; i++) {
            int raw = at | (i == 0 ? 1 : 0);
            buf.putInt(indexAt + i * 4, raw);
            if (i < frames) {
                at += framePackets[i].length;
            }
        }
        buf.position(firstFrame);
        for (byte[] p : framePackets) {
            buf.put(p);
        }
        return buf.array();
    }

    @Test
    void parsesIntroHeaderFields() {
        // mw_intro.bik shape as probed: 1280x720@24, one silent-flag track.
        byte[] data = file(2, 1280, 720, 24, 1, 0, 1, new byte[][]{new byte[10], new byte[7]});
        BinkHeader h = BinkHeader.parse(data, "mw_intro.bik");
        assertEquals(1280, h.width());
        assertEquals(720, h.height());
        assertEquals(24, h.fpsNumerator());
        assertEquals(1, h.fpsDenominator());
        assertEquals(0, h.videoFlags());
        assertEquals(1, h.audioTracks());
        assertEquals(1, h.tracks().size());
        assertEquals(44100, h.tracks().get(0).sampleRate());
        assertEquals(2, h.frames());
    }

    @Test
    void frameIndexAndVideoPacketSlicing() {
        // Frame 0: audio packet (size 8 covering decoded-size word + 4 bytes) + video "VID0".
        // Even total length keeps frame 1's offset even (bit 0 is the key flag).
        ByteBuffer f0 = ByteBuffer.allocate(4 + 8 + 4).order(ByteOrder.LITTLE_ENDIAN);
        f0.putInt(8);
        f0.putInt(99);
        f0.put(new byte[]{1, 2, 3, 4});
        f0.put("VID0".getBytes(StandardCharsets.US_ASCII));
        // Frame 1: silent track (size 0) + video "VID1!".
        ByteBuffer f1 = ByteBuffer.allocate(4 + 5).order(ByteOrder.LITTLE_ENDIAN);
        f1.putInt(0);
        f1.put("VID1!".getBytes(StandardCharsets.US_ASCII));
        byte[] data = file(2, 640, 480, 30, 1, 0, 1, new byte[][]{f0.array(), f1.array()});
        BinkHeader h = BinkHeader.parse(data, "synthetic.bik");

        BinkHeader.FrameOffset off0 = BinkHeader.frameOffset(data, h, 0);
        assertTrue(off0.keyFrame());
        assertEquals(h.firstFrameOffset(), off0.offset());
        assertFalse(BinkHeader.frameOffset(data, h, 1).keyFrame());

        byte[] v0 = BinkHeader.videoPacket(data, h, 0);
        assertEquals("VID0", new String(v0, StandardCharsets.US_ASCII));
        byte[] v1 = BinkHeader.videoPacket(data, h, 1);
        assertEquals("VID1!", new String(v1, StandardCharsets.US_ASCII));
    }

    @Test
    void rejectsForeignAndTruncatedInput() {
        assertThrows(IllegalArgumentException.class,
            () -> BinkHeader.parse(new byte[BinkHeader.FIXED_BYTES], "zeros.bik"));
        assertThrows(IllegalArgumentException.class,
            () -> BinkHeader.parse(new byte[8], "short.bik"));
        assertThrows(IllegalArgumentException.class,
            () -> BinkHeader.parse(null, "null.bik"));
    }
}
