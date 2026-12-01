package io.github.sosgames.engine.lua;

/** Host the {@code lua.*} commands read. Games bind the host under inspection. */
public final class LuaProbe {
    private static volatile LuaHost host;

    private LuaProbe() {
    }

    public static void bind(LuaHost host) {
        LuaProbe.host = host;
    }

    public static LuaHost host() {
        return host;
    }
}
