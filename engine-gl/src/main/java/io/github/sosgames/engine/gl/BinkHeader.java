package io.github.sosgames.engine.gl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Bink container header and frame index (BIKi), layout verified
 * against ffprobe on shipped files (mw_intro.bik 1280x720@24,
 * bethesda logo 1920x1080@60) and the DLL-derived layout notes:
 * magic, file size, frames, largest frame, frames again, width,
 * height, fps numerator/denominator, video flags (0x100000 alpha,
 * 0x20000 grayscale, 0x8000 newer colours), audio track count,
 * then per track a largest-packet u32, an (sample rate u16,
 * flags u16) pair, and a track id u32, then frames+1 frame offset
 * u32s (bit 0 set on key frames). Frame decoding itself is not
 * here yet; this is the container seam the decoder hangs off,
 * mirroring {@link DdsParser}. Bytes in, records out; short or
 * foreign input is rejected with {@link IllegalArgumentException}.
 */
public record BinkHeader(long fileSize, int frames, int largestPacket,
                         int width, int height, int fpsNumerator, int fpsDenominator,
                         int videoFlags, int audioTracks,
                         java.util.List<AudioTrack> tracks) {

    /** One audio track's header row (largest packet, rate/flags, id). */
    public record AudioTrack(int largestPacket, int sampleRate, int flags, int id) {
    }

    /** Fixed header bytes through the audio track count. */
    public static final int FIXED_BYTES = 44;

    /** Convenience constructor without track rows. */
    public BinkHeader(long fileSize, int frames, int largestPacket,
                      int width, int height, int fpsNumerator, int fpsDenominator,
                      int videoFlags, int audioTracks) {
        this(fileSize, frames, largestPacket, width, height, fpsNumerator, fpsDenominator,
            videoFlags, audioTracks, java.util.List.of());
    }

    /** Byte offset where the frame offset index starts. */
    public int indexOffset() {
        return FIXED_BYTES + audioTracks * 12;
    }

    /** Byte offset where the first frame packet starts (index consumed). */
    public int firstFrameOffset() {
        return indexOffset() + (frames + 1) * 4;
    }

    /** Parse the header and track rows from the start of a Bink stream. */
    public static BinkHeader parse(byte[] data, String name) {
        if (data == null || data.length < FIXED_BYTES) {
            throw new IllegalArgumentException("Truncated Bink header in " + name);
        }
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int magic = buf.getInt();
        if (magic != 0x694B4942 && magic != 0x624B4942) { // "BIKi" / "BIKb"
            throw new IllegalArgumentException("Not a Bink file: " + name);
        }
        long fileSize = buf.getInt() & 0xFFFFFFFFL;
        int frames = buf.getInt();
        int largestPacket = buf.getInt();
        buf.getInt(); // frames again
        int width = buf.getInt();
        int height = buf.getInt();
        int fpsNumerator = buf.getInt();
        int fpsDenominator = buf.getInt();
        int videoFlags = buf.getInt();
        int audioTracks = buf.getInt();
        if (audioTracks < 0 || audioTracks > 16
                || data.length < FIXED_BYTES + audioTracks * 12) {
            throw new IllegalArgumentException("Bad Bink audio track table in " + name);
        }
        java.util.List<AudioTrack> tracks = new java.util.ArrayList<>();
        for (int i = 0; i < audioTracks; i++) {
            int largest = buf.getInt();
            int sampleRate = buf.getShort() & 0xFFFF;
            int flags = buf.getShort() & 0xFFFF;
            int id = buf.getInt();
            tracks.add(new AudioTrack(largest, sampleRate, flags, id));
        }
        return new BinkHeader(fileSize, frames, largestPacket, width, height,
            fpsNumerator, fpsDenominator, videoFlags, audioTracks, tracks);
    }

    /**
     * Frame offset index entry: absolute byte offset of the frame
     * packet with the key-frame bit (bit 0) masked out.
     */
    public record FrameOffset(int offset, boolean keyFrame) {
    }

    /** Read frame {@code index} (0..frames) from the offset index. */
    public static FrameOffset frameOffset(byte[] data, BinkHeader header, int index) {
        int at = header.indexOffset() + index * 4;
        if (data == null || index < 0 || index > header.frames() || at + 4 > data.length) {
            throw new IllegalArgumentException("Bink frame index out of range: " + index);
        }
        int raw = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(at);
        // The sentinel entry (index == frames) is the plain file size: no flag bit.
        return index >= header.frames()
            ? new FrameOffset(raw, false)
            : new FrameOffset(raw & ~1, (raw & 1) != 0);
    }

    /**
     * Video packet slice of frame {@code index}: skips each audio
     * track's packet (u32 size covering its decoded-size word plus
     * bytes; a bare u32 zero when silent) and returns the rest up
     * to the next frame offset (or file end for the last frame
     * minus the trailing u32 when present in the index).
     */
    public static byte[] videoPacket(byte[] data, BinkHeader header, int index) {
        FrameOffset start = frameOffset(data, header, index);
        int end = index < header.frames()
            ? frameOffset(data, header, index + 1).offset()
            : data.length;
        int at = start.offset();
        if (at < 0 || at > end || end > data.length) {
            throw new IllegalArgumentException("Bad Bink frame packet bounds: " + index);
        }
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for (int track = 0; track < header.audioTracks(); track++) {
            if (at + 4 > end) {
                throw new IllegalArgumentException("Truncated Bink audio packet: " + index);
            }
            int size = buf.getInt(at);
            at += 4;
            if (size != 0) {
                // Size covers the decoded-size word plus the packet bytes
                // (confirmed against ffprobe packet positions).
                at += size;
            }
            if (at > end) {
                throw new IllegalArgumentException("Bink audio packet overruns frame: " + index);
            }
        }
        byte[] out = new byte[end - at];
        System.arraycopy(data, at, out, 0, out.length);
        return out;
    }

    /**
     * Audio packet slice of frame {@code index} for {@code track}:
     * the demuxer packet (decoded-size word plus coefficient
     * bytes) in track order, or null when the track is silent in
     * this frame (a bare zero size word).
     */
    public static byte[] audioPacket(byte[] data, BinkHeader header, int track, int index) {
        if (track < 0 || track >= header.audioTracks()) {
            throw new IllegalArgumentException("Bink audio track out of range: " + track);
        }
        FrameOffset start = frameOffset(data, header, index);
        int end = index < header.frames()
            ? frameOffset(data, header, index + 1).offset()
            : data.length;
        int at = start.offset();
        if (at < 0 || at > end || end > data.length) {
            throw new IllegalArgumentException("Bad Bink frame packet bounds: " + index);
        }
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for (int t = 0; t < header.audioTracks(); t++) {
            if (at + 4 > end) {
                throw new IllegalArgumentException("Truncated Bink audio packet: " + index);
            }
            int size = buf.getInt(at);
            at += 4;
            if (size < 0 || at + size > end) {
                throw new IllegalArgumentException("Bink audio packet overruns frame: " + index);
            }
            if (t == track) {
                if (size == 0) {
                    return null;
                }
                byte[] out = new byte[size];
                System.arraycopy(data, at, out, 0, size);
                return out;
            }
            at += size;
        }
        throw new IllegalArgumentException("Bink audio track out of range: " + track);
    }
}
