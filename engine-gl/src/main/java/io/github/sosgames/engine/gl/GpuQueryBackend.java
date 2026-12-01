package io.github.sosgames.engine.gl;

/** GL timer-query calls, keyed by the ring slot. {@link #available} must not block. */
public interface GpuQueryBackend {
    void begin(int slot);

    void end(int slot);

    boolean available(int slot);

    long nanos(int slot);
}
