package io.github.sosgames.engine.mod;

import java.util.Locale;

/**
 * Virtual paths. Backslashes become slashes, leading and trailing slashes drop,
 * repeated slashes collapse, and {@code .} / {@code ..} segments are rejected.
 * {@link Normal#key()} is the case-folded lookup key. {@link Normal#path()} keeps
 * the caller's casing for diagnostics.
 */
public final class VfsPaths {
    private VfsPaths() {
    }

    public record Normal(String key, String path) {
    }

    public static Normal normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("path");
        }
        String converted = raw.replace('\\', '/').trim();
        int start = 0;
        int end = converted.length();
        while (start < end && converted.charAt(start) == '/') {
            start++;
        }
        while (end > start && converted.charAt(end - 1) == '/') {
            end--;
        }
        if (start >= end) {
            throw invalid();
        }
        StringBuilder path = new StringBuilder(end - start);
        int i = start;
        while (i < end) {
            int slash = indexOfSlash(converted, i, end);
            if (slash == i) {
                i++;
                continue;
            }
            int stop = slash < 0 ? end : slash;
            String segment = converted.substring(i, stop);
            validateSegment(segment);
            if (!path.isEmpty()) {
                path.append('/');
            }
            path.append(segment);
            if (slash < 0) {
                break;
            }
            i = slash + 1;
        }
        if (path.isEmpty()) {
            throw invalid();
        }
        String display = path.toString();
        return new Normal(display.toLowerCase(Locale.ROOT), display);
    }

    public static String key(String raw) {
        return normalize(raw).key();
    }

    private static int indexOfSlash(String text, int from, int end) {
        int slash = text.indexOf('/', from);
        if (slash < 0 || slash > end) {
            return -1;
        }
        return slash;
    }

    private static void validateSegment(String segment) {
        if (segment.equals(".") || segment.equals("..")) {
            throw new IllegalArgumentException("path escapes the source root");
        }
        if (segment.indexOf(':') >= 0 || segment.indexOf('\0') >= 0) {
            throw invalid();
        }
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                throw invalid();
            }
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("invalid path");
    }
}
