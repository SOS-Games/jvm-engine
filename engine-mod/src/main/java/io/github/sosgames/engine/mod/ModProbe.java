package io.github.sosgames.engine.mod;

/** Host the {@code mod.*} commands read. Games bind the host under inspection. */
public final class ModProbe {
    private static volatile ModHost host;

    private ModProbe() {
    }

    public static void bind(ModHost host) {
        ModProbe.host = host;
    }

    public static ModHost host() {
        return host;
    }
}
