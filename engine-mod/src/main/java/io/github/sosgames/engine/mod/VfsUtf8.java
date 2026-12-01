package io.github.sosgames.engine.mod;

import java.nio.charset.StandardCharsets;

/** UTF-8 text from a virtual file. A leading UTF-8 BOM is dropped so Lua can compile the source. */
final class VfsUtf8 {
    private VfsUtf8() {
    }

    static String decode(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("bytes");
        }
        int offset = 0;
        if (bytes.length >= 3
                && (bytes[0] & 0xff) == 0xef
                && (bytes[1] & 0xff) == 0xbb
                && (bytes[2] & 0xff) == 0xbf) {
            offset = 3;
        }
        return new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
    }
}
