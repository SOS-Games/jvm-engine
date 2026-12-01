package io.github.sosgames.engine.mod;

import java.io.InputStream;
import java.util.List;

/**
 * One read-only layer of a {@link LayeredVfs}. Games implement this for formats
 * this module does not know. A Bethesda {@code .bsa} reader in {@code jvm-mw} is
 * the expected example: implement {@link #list()}, {@link #open(String)}, and
 * {@link #type()}, and mount the result with the other layers.
 * <p>
 * Paths accepted by {@link #exists(String)}, {@link #open(String)}, and {@link #read(String)}
 * are normalized with {@link VfsPaths}. Lookup is case-insensitive.
 * {@link #list()} returns each file once, with the source's original casing and
 * forward slashes. {@code .} and {@code ..} are rejected, not resolved.
 * Implementations are read-only and safe to call with no GL context.
 */
public interface VfsSource extends AutoCloseable {
    String id();

    String displayName();

    /**
     * Short kind used in diagnostics, such as {@code directory}, {@code zip},
     * {@code memory}, or a game-defined kind such as {@code bsa}.
     */
    String type();

    List<String> list();

    boolean exists(String path);

    InputStream open(String path);

    byte[] read(String path);

    @Override
    default void close() {
    }
}
