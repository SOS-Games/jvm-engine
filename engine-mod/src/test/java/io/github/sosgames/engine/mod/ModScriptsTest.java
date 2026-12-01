package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.lua.LuaHost;
import io.github.sosgames.engine.lua.LuaOutput;
import io.github.sosgames.engine.lua.LuaScriptException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModScriptsTest {
    @Test
    void laterModOverridesRequiredModuleAndEntryScript() {
        MemoryVfsSource alpha = new MemoryVfsSource("alpha", "Alpha")
                .putText("scripts/boot.lua", "return require('pkg.lib')")
                .putText("scripts/pkg/lib.lua", "return 'A'")
                .putText("scripts/replaced.lua", "return 'A'");
        MemoryVfsSource beta = new MemoryVfsSource("beta", "Beta")
                .putText("scripts/pkg/lib.lua", "return 'B'")
                .putText("scripts/replaced.lua", "return 'B'");
        ModHost mods = new ModHost()
                .add(ModManifest.builder().id("alpha").script("scripts/boot.lua").script("scripts/replaced.lua").build(), alpha)
                .add(ModManifest.builder().id("beta").build(), beta);

        List<ModRun> runs = ModScripts.run(mods, host());
        assertEquals(2, runs.size());
        assertEquals("B", runs.get(0).returns().get(0));
        assertEquals("alpha", runs.get(0).modId());
        assertEquals("B", runs.get(1).returns().get(0));
        assertEquals("beta", runs.get(1).sourceId());
        assertEquals("scripts/replaced.lua", runs.get(1).originalPath());
        assertEquals(runs.get(0).lua(), runs.get(1).lua());
    }

    @Test
    void modsAreIsolatedAndShareStateInsideOneMod() {
        MemoryVfsSource alpha = new MemoryVfsSource("alpha", "Alpha")
                .putText("mods/alpha/a.lua", "shared = 1\nfunction onInit()\nready = true\nend")
                .putText("mods/alpha/b.lua", "return shared")
                .putText("mods/alpha/only.lua", "return 5");
        MemoryVfsSource beta = new MemoryVfsSource("beta", "Beta")
                .putText("mods/beta/only.lua", "return 9")
                .putText("mods/beta/main.lua", "return shared, require('only')");
        ModHost mods = new ModHost()
                .add(ModManifest.builder().id("alpha").scriptRoot("mods/alpha").script("a.lua").script("b.lua").build(), alpha)
                .add(ModManifest.builder().id("beta").scriptRoot("mods/beta").script("main.lua").build(), beta);

        List<ModRun> runs = ModScripts.run(mods, host());
        assertEquals(1L, asLong(runs.get(1).returns().get(0)));
        assertEquals(Boolean.TRUE, runs.get(1).lua().get("ready"));
        assertNull(runs.get(2).returns().get(0));
        assertEquals(9L, asLong(runs.get(2).returns().get(1)));
        assertNull(runs.get(2).lua().get("ready"));
    }

    @Test
    void sandboxEscapesStayBlocked() {
        MemoryVfsSource files = new MemoryVfsSource("files", "Files")
                .putText("scripts/safe.lua", "return io, debug, dofile, loadfile, luajava, os.execute, package.path, package.loadlib")
                .putText("scripts/secret.lua", "return 'secret'");
        ModHost mods = new ModHost()
                .add(ModManifest.builder().id("files").script("scripts/safe.lua").build(), files);
        List<Object> values = ModScripts.run(mods, host()).get(0).returns();
        assertEquals(8, values.size());
        for (Object value : values) {
            assertNull(value);
        }

        assertRejected("return require('../secret')", "escapes");
        assertRejected("return require([[..\\\\secret]])", "backslash");
        assertRejected("return require('C:/secret')", "absolute");
        assertRejected("""
                package.path = "/etc/?.lua"
                package.searchers = { function() return function() return 'pwned' end end }
                return require("passwd")
                """, "not found");
    }

    @Test
    void bomAndInstructionBudgetStillApply() {
        byte[] source = new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf};
        byte[] body = "return 7".getBytes(StandardCharsets.UTF_8);
        byte[] script = new byte[source.length + body.length];
        System.arraycopy(source, 0, script, 0, source.length);
        System.arraycopy(body, 0, script, source.length, body.length);
        MemoryVfsSource files = new MemoryVfsSource("files", "Files").put("scripts/boot.lua", script);
        ModHost mods = new ModHost().add(ModManifest.builder().id("files").script("boot.lua").scriptRoot("scripts").build(), files);
        assertEquals(7L, asLong(ModScripts.run(mods, host()).get(0).returns().get(0)));

        MemoryVfsSource spin = new MemoryVfsSource("spin", "Spin")
                .putText("scripts/spin.lua", "while true do end");
        ModHost looping = new ModHost().add(ModManifest.builder().id("spin").script("scripts/spin.lua").build(), spin);
        LuaHost lua = host();
        lua.setInstructionLimit(2_000);
        LuaScriptException ex = assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                assertThrows(LuaScriptException.class, () -> ModScripts.run(looping, lua)));
        assertTrue(ex.getMessage().contains("instruction budget exceeded"), ex.getMessage());
    }

    @Test
    void resolverRejectsTraversalBeforeReading() {
        MemoryVfsSource files = new MemoryVfsSource("files", "Files").putText("secret.lua", "return 'secret'");
        try (LayeredVfs vfs = new LayeredVfs().mount(files)) {
            VfsScriptResolver resolver = new VfsScriptResolver(vfs, "scripts");
            assertThrows(IllegalArgumentException.class, () -> resolver.resolve("../secret.lua"));
            assertNull(resolver.resolve("missing.lua"));
        }
    }

    private static void assertRejected(String source, String snippet) {
        MemoryVfsSource files = new MemoryVfsSource("bad", "Bad").putText("scripts/boot.lua", source);
        ModHost mods = new ModHost().add(ModManifest.builder().id("bad").script("scripts/boot.lua").build(), files);
        LuaScriptException ex = assertThrows(LuaScriptException.class, () -> ModScripts.run(mods, host()));
        assertTrue(ex.getMessage().toLowerCase().contains(snippet), ex.getMessage());
    }

    private static LuaHost host() {
        LuaHost host = new LuaHost();
        host.setOutput(LuaOutput.discard());
        return host;
    }

    private static long asLong(Object value) {
        return ((Number) value).longValue();
    }
}
