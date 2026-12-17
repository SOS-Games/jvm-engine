package io.github.sosgames.engine.gl;

import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Decoded images and uploaded textures by caller key, with hit/miss
 * accounting for the {@code gl.textures} command. A key resolves its
 * path rules outside (the game passes the key and the decode supplier);
 * this cache owns decode-once storage, upload-once handles, and
 * disposal. Disposing a key forgets its handle in the state cache
 * before deleting it, so a recycled GL id never inherits stale
 * wrap/filter memory.
 *
 * <p>Decode suppliers run under the entry lock and must return null for
 * a missing or unreadable image instead of throwing; a null result is
 * cached as missing and later calls return it without re-decoding.
 * Upload runs on the caller's thread (the GL thread in practice).
 * Safe for concurrent decode on worker threads plus upload on one
 * thread, which is the split callers use.
 */
public final class TextureCache {
    private static final class Entry {
        volatile DdsImage image;
        volatile boolean decoded;
        volatile int handle;
        volatile long bytes;
    }

    private final TextureBackend backend;
    private final GlStateCache forgetCache;
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong misses = new AtomicLong();

    /**
     * @param backend upload/delete implementation
     * @param forgetCache cache that forgets deleted handles; may be null
     *                    when the caller forgets elsewhere, but then a
     *                    recycled id can skip wrap/filter setup
     */
    public TextureCache(TextureBackend backend, GlStateCache forgetCache) {
        if (backend == null) {
            throw new IllegalArgumentException("backend");
        }
        this.backend = backend;
        this.forgetCache = forgetCache;
    }

    /**
     * The decoded image for a key, decoding once on first use. Returns
     * null when the supplier reported the image missing; that outcome
     * is cached until {@link #dispose(String)}.
     */
    public DdsImage image(String key, Supplier<DdsImage> decode) {
        Entry entry = entries.computeIfAbsent(key, k -> new Entry());
        if (entry.decoded) {
            hits.incrementAndGet();
            return entry.image;
        }
        synchronized (entry) {
            if (!entry.decoded) {
                entry.image = decode.get();
                entry.decoded = true;
                misses.incrementAndGet();
            } else {
                hits.incrementAndGet();
            }
            return entry.image;
        }
    }

    /** True when a decode outcome (image or missing) is already cached for the key. */
    public boolean hasImage(String key) {
        Entry entry = entries.get(key);
        return entry != null && entry.decoded;
    }

    /**
     * The uploaded handle for a key, uploading the given image on first
     * use. Returns 0 when the image is null or not {@link DdsImage#usable() usable}.
     * A backend upload that throws leaves the handle at 0 with the image
     * retained, so the next call retries the upload instead of latching
     * the texture missing.
     */
    public int texture(String key, DdsImage image) {
        if (image == null || !image.usable()) {
            return 0;
        }
        Entry entry = entries.computeIfAbsent(key, k -> new Entry());
        if (entry.handle != 0) {
            return entry.handle;
        }
        synchronized (entry) {
            if (entry.handle == 0) {
                entry.image = image;
                entry.decoded = true;
                entry.handle = backend.upload(image);
                entry.bytes = image.bytes();
            }
            return entry.handle;
        }
    }

    /** The already-uploaded handle for a key, or 0. Never uploads. */
    public int handle(String key) {
        Entry entry = entries.get(key);
        return entry == null ? 0 : entry.handle;
    }

    /** Forget and delete one key's texture, if it was uploaded. Idempotent. */
    public void dispose(String key) {
        Entry entry = entries.remove(key);
        if (entry == null || entry.handle == 0) {
            return;
        }
        if (forgetCache != null) {
            forgetCache.forgetTexture(entry.handle);
        }
        backend.delete(entry.handle);
    }

    /** Forget and delete every cached texture, decoded images included. */
    public void disposeAll() {
        for (String key : new ArrayList<>(entries.keySet())) {
            dispose(key);
        }
    }

    /** Uploaded textures currently held. */
    public int count() {
        int n = 0;
        for (Entry entry : entries.values()) {
            if (entry.handle != 0) {
                n++;
            }
        }
        return n;
    }

    /** Sum of uploaded level bytes over held textures. */
    public long bytes() {
        long total = 0;
        for (Entry entry : entries.values()) {
            if (entry.handle != 0) {
                total += entry.bytes;
            }
        }
        return total;
    }

    /** {@link #image} calls served from the decode cache. */
    public long hits() {
        return hits.get();
    }

    /** {@link #image} calls that ran the decode supplier. */
    public long misses() {
        return misses.get();
    }
}
