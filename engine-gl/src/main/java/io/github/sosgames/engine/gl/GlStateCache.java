package io.github.sosgames.engine.gl;

import java.util.Arrays;

/**
 * Remembers the GL bindings a backend last issued. A method that returns false
 * means the value is already current and the backend can skip the call.
 * Texture wrap and filter are remembered per texture id, like the mesh binds
 * in a scene renderer. Call {@link #invalidate} after anything else touches
 * GL state behind this cache.
 */
public final class GlStateCache {
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private final int[] textures;
    private int[] texKeys;
    /** Per-slot state: 0 empty, 1 live, 2 tombstone (forgotten; probe runs pass over it). */
    private byte[] texState;
    private int[] texWrap;
    private int[] texFilter;
    private int texMask;
    private int texCount;
    private int texTombstones;
    private int program = UNKNOWN;
    private int blend = -1;
    private int depthTest = -1;
    private int cull = -1;
    private int issued;
    private int skipped;

    public GlStateCache(int textureUnits) {
        this(textureUnits, 1024);
    }

    public GlStateCache(int textureUnits, int textureEntries) {
        if (textureUnits < 1) {
            throw new IllegalArgumentException("textureUnits must be >= 1");
        }
        if (textureEntries < 2) {
            throw new IllegalArgumentException("textureEntries must be >= 2");
        }
        int entries = 2;
        while (entries < textureEntries) {
            entries <<= 1;
        }
        textures = new int[textureUnits];
        Arrays.fill(textures, UNKNOWN);
        texKeys = new int[entries];
        texState = new byte[entries];
        texWrap = new int[entries];
        Arrays.fill(texWrap, UNKNOWN);
        texFilter = new int[entries];
        Arrays.fill(texFilter, UNKNOWN);
        texMask = entries - 1;
    }

    public boolean bindProgram(int program) {
        if (this.program == program) {
            skipped++;
            return false;
        }
        this.program = program;
        issued++;
        return true;
    }

    /** Forget only the bound program. Texture and wrap/filter memory stays. */
    public void invalidateProgram() {
        program = UNKNOWN;
    }

    public boolean bindTexture(int unit, int texture) {
        if (unit < 0 || unit >= textures.length) {
            throw new IndexOutOfBoundsException("texture unit " + unit);
        }
        if (textures[unit] == texture) {
            skipped++;
            return false;
        }
        textures[unit] = texture;
        issued++;
        return true;
    }

    public boolean setTextureWrap(int texture, int wrapS, int wrapT) {
        int slot = texSlot(texture, true);
        int packed = wrapS | (wrapT << 16);
        if (slot < 0) {
            issued++;
            return true;
        }
        if (texWrap[slot] == packed) {
            skipped++;
            return false;
        }
        texWrap[slot] = packed;
        issued++;
        return true;
    }

    public boolean setTextureFilter(int texture, int minFilter, int magFilter) {
        int slot = texSlot(texture, true);
        int packed = minFilter | (magFilter << 16);
        if (slot < 0) {
            issued++;
            return true;
        }
        if (texFilter[slot] == packed) {
            skipped++;
            return false;
        }
        texFilter[slot] = packed;
        issued++;
        return true;
    }

    /**
     * Forget one texture id, for after its GL object is deleted and the id may be
     * recycled. Leaves a tombstone so probe runs passing through the slot still
     * reach the entries behind it. Rule for callers: deleting a GL texture means
     * forgetting it here first, before the driver can recycle the id for a
     * texture with different wrap or filter.
     */
    public void forgetTexture(int texture) {
        int slot = texSlot(texture, false);
        if (slot >= 0) {
            texState[slot] = 2;
            texWrap[slot] = UNKNOWN;
            texFilter[slot] = UNKNOWN;
            texCount--;
            texTombstones++;
        }
    }

    private static int hash(int texture) {
        int h = texture * 0x9E3779B1;
        return h ^ (h >>> 16);
    }

    private int texSlot(int texture, boolean create) {
        int slot = hash(texture) & texMask;
        int tombstone = -1;
        int probed = 0;
        while (true) {
            byte state = texState[slot];
            if (state == 0) {
                if (!create) {
                    return -1;
                }
                if (tombstone < 0 && (texCount + texTombstones + 1) * 2 > texState.length) {
                    grow();
                    return texSlot(texture, true);
                }
                int target = tombstone >= 0 ? tombstone : slot;
                if (texState[target] == 2) {
                    texTombstones--;
                }
                texState[target] = 1;
                texKeys[target] = texture;
                texCount++;
                return target;
            }
            if (state == 1 && texKeys[slot] == texture) {
                return slot;
            }
            if (state == 2 && tombstone < 0) {
                tombstone = slot;
            }
            slot = (slot + 1) & texMask;
            if (++probed > texMask + 1) {
                // Unreachable while growth keeps the load under half.
                if (!create) {
                    return -1;
                }
                grow();
                return texSlot(texture, true);
            }
        }
    }

    /** Double the table and rehash live entries, dropping tombstones. */
    private void grow() {
        int[] oldKeys = texKeys;
        byte[] oldState = texState;
        int[] oldWrap = texWrap;
        int[] oldFilter = texFilter;
        int entries = oldState.length << 1;
        texKeys = new int[entries];
        texState = new byte[entries];
        texWrap = new int[entries];
        Arrays.fill(texWrap, UNKNOWN);
        texFilter = new int[entries];
        Arrays.fill(texFilter, UNKNOWN);
        texMask = entries - 1;
        texTombstones = 0;
        texCount = 0;
        for (int i = 0; i < oldState.length; i++) {
            if (oldState[i] == 1) {
                int slot = texSlot(oldKeys[i], true);
                texWrap[slot] = oldWrap[i];
                texFilter[slot] = oldFilter[i];
            }
        }
    }

    public boolean setBlend(boolean enabled) {
        int next = enabled ? 1 : 0;
        if (blend == next) {
            skipped++;
            return false;
        }
        blend = next;
        issued++;
        return true;
    }

    public boolean setDepthTest(boolean enabled) {
        int next = enabled ? 1 : 0;
        if (depthTest == next) {
            skipped++;
            return false;
        }
        depthTest = next;
        issued++;
        return true;
    }

    public boolean setCull(boolean enabled) {
        int next = enabled ? 1 : 0;
        if (cull == next) {
            skipped++;
            return false;
        }
        cull = next;
        issued++;
        return true;
    }

    public int issued() {
        return issued;
    }

    public int skipped() {
        return skipped;
    }

    /** Forget every remembered value without clearing the counters. */
    public void invalidate() {
        program = UNKNOWN;
        blend = -1;
        depthTest = -1;
        cull = -1;
        Arrays.fill(textures, UNKNOWN);
        Arrays.fill(texState, (byte) 0);
        Arrays.fill(texWrap, UNKNOWN);
        Arrays.fill(texFilter, UNKNOWN);
        texCount = 0;
        texTombstones = 0;
    }

    public void reset() {
        invalidate();
        issued = 0;
        skipped = 0;
    }
}
