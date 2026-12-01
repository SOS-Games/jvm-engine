package io.github.sosgames.engine.mod;

import java.util.List;

/**
 * One diagnostic from {@link LoadOrder}. {@link #related()} carries the other ids
 * (the missing master, the earlier duplicate, or the cycle members) without parsing
 * {@link #message()}.
 */
public record ModDiagnostic(
        String severity,
        String code,
        String mod,
        String message,
        List<String> related) {
    public ModDiagnostic {
        if (!"error".equals(severity) && !"warning".equals(severity)) {
            throw new IllegalArgumentException("severity");
        }
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code");
        }
        if (mod == null) {
            throw new IllegalArgumentException("mod");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message");
        }
        related = related == null ? List.of() : List.copyOf(related);
    }

    public boolean error() {
        return "error".equals(severity);
    }

    public static ModDiagnostic error(String code, String mod, String message, List<String> related) {
        return new ModDiagnostic("error", code, mod == null ? "" : mod, message, related);
    }

    public static ModDiagnostic warning(String code, String mod, String message, List<String> related) {
        return new ModDiagnostic("warning", code, mod == null ? "" : mod, message, related);
    }
}
