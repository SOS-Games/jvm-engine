package io.github.sosgames.engine.mod;

/** A virtual file is missing, a source is closed, or an archive cannot be read. */
public final class VfsException extends RuntimeException {
    public VfsException(String message) {
        super(message);
    }

    public VfsException(String message, Throwable cause) {
        super(message, cause);
    }

    static VfsException notFound(String path) {
        return new VfsException("not found: " + path);
    }
}
