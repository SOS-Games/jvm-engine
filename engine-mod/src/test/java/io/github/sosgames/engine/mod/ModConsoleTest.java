package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.console.HeadlessCli;
import io.github.sosgames.engine.console.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModConsoleTest {
    @AfterEach
    void unbind() {
        ModProbe.bind(null);
    }

    @Test
    void commandsWorkWhenNothingIsBound() {
        ModProbe.bind(null);
        Json.Obj list = data("mod.list");
        assertFalse(list.bool("bound"));
        assertEquals(0, list.arr("mods").size());
        assertEquals(0, list.arr("layers").size());

        Json.Obj conflicts = data("mod.conflicts");
        assertFalse(conflicts.bool("bound"));
        assertEquals(0, conflicts.arr("conflicts").size());

        Json.Obj validate = data("mod.validate");
        assertFalse(validate.bool("bound"));
        assertTrue(validate.bool("ok"));
        assertEquals(0, validate.arr("diagnostics").size());

        Json.Obj missing = data("mod.resolve", "textures/foo.dds");
        assertFalse(missing.bool("bound"));
        assertFalse(missing.bool("found"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(new String[]{"mod.resolve"}, new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(1, code);
        Json.Obj root = (Json.Obj) Json.parse(out.toString(StandardCharsets.UTF_8).trim());
        assertEquals("missing path", root.str("error"));

        int bad = HeadlessCli.run(new String[]{"mod.resolve", ".."}, new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        assertEquals(1, bad);
    }

    @Test
    void listResolveConflictsAndValidateReportTheMountedHost() {
        MemoryVfsSource dataFiles = new MemoryVfsSource("data", "Data Files");
        dataFiles.putText("textures/foo.dds", "data");
        ArchiveSource beta = new ArchiveSource("beta-bsa", "Beta.bsa");
        beta.putText("textures\\foo.dds", "beta");
        MemoryVfsSource alpha = new MemoryVfsSource("alpha-dir", "Alpha files");
        alpha.putText("Textures/Foo.DDS", "alpha");
        MemoryVfsSource off = new MemoryVfsSource("off-dir", "Off");
        off.putText("textures/foo.dds", "off");

        ModHost host = new ModHost()
                .addBase(dataFiles)
                .add(ModManifest.builder().id("alpha").name("Alpha").version("1").script("scripts/boot.lua").build(), alpha)
                .add(ModManifest.builder().id("beta").name("Beta").version("2").master("alpha").build(), beta)
                .add(ModManifest.builder().id("off").enabled(false).build(), off);
        ModProbe.bind(host);

        Json.Obj list = data("mod.list");
        assertTrue(list.bool("bound"));
        assertEquals(3, list.arr("mods").size());
        Json.Obj first = (Json.Obj) list.arr("mods").get(0);
        assertEquals("alpha", first.str("id"));
        assertEquals("Alpha", first.str("name"));
        assertEquals("1", first.str("version"));
        assertTrue(first.bool("enabled"));
        assertEquals("memory", ((Json.Obj) first.arr("sources").get(0)).str("type"));
        Json.Obj third = (Json.Obj) list.arr("mods").get(2);
        assertEquals("off", third.str("id"));
        assertFalse(third.bool("enabled"));
        Json.Obj betaMod = (Json.Obj) list.arr("mods").get(1);
        assertEquals("alpha", ((Json.Str) betaMod.arr("dependencies").get(0)).value());

        assertEquals(3, list.arr("layers").size());
        Json.Obj base = (Json.Obj) list.arr("layers").get(0);
        assertEquals("base", base.str("role"));
        assertEquals("memory", base.str("sourceType"));
        assertEquals("data", base.str("sourceId"));
        Json.Obj bsa = (Json.Obj) list.arr("layers").get(2);
        assertEquals("mod", bsa.str("role"));
        assertEquals("beta", bsa.str("mod"));
        assertEquals("bsa", bsa.str("sourceType"));
        assertEquals("beta-bsa", bsa.str("sourceId"));

        Json.Obj resolved = data("mod.resolve", "textures\\foo.dds");
        assertTrue(resolved.bool("found"));
        assertEquals("textures/foo.dds", resolved.str("key"));
        assertEquals("textures/foo.dds", resolved.str("originalPath"));
        assertEquals("beta-bsa", resolved.str("sourceId"));
        assertEquals("bsa", resolved.str("sourceType"));
        assertEquals(2, resolved.arr("shadowed").size());
        assertEquals("data", ((Json.Obj) resolved.arr("shadowed").get(0)).str("sourceId"));
        assertEquals("alpha-dir", ((Json.Obj) resolved.arr("shadowed").get(1)).str("sourceId"));
        assertEquals("Textures/Foo.DDS", ((Json.Obj) resolved.arr("shadowed").get(1)).str("path"));

        Json.Obj absent = data("mod.resolve", "nope.txt");
        assertFalse(absent.bool("found"));
        assertTrue(absent.bool("bound"));

        Json.Obj conflicts = data("mod.conflicts");
        assertEquals(1, conflicts.arr("conflicts").size());
        Json.Obj conflict = (Json.Obj) conflicts.arr("conflicts").get(0);
        assertEquals("beta-bsa", conflict.str("sourceId"));
        assertEquals("textures/foo.dds", conflict.str("key"));

        Json.Obj validate = data("mod.validate");
        assertTrue(validate.bool("ok"));
        assertEquals(0L, validate.lng("errors"));
        assertEquals("alpha", ((Json.Str) validate.arr("order").get(0)).value());
        assertEquals("beta", ((Json.Str) validate.arr("order").get(1)).value());

        Json.Arr commands = data("help").arr("commands");
        Set<String> names = new HashSet<>();
        for (int i = 0; i < commands.size(); i++) {
            names.add(((Json.Obj) commands.get(i)).str("name"));
        }
        assertTrue(names.contains("mod.list"));
        assertTrue(names.contains("mod.resolve"));
        assertTrue(names.contains("mod.conflicts"));
        assertTrue(names.contains("mod.validate"));
    }

    @Test
    void validateReportsLoadOrderAndMissingMasters() {
        ModHost order = new ModHost()
                .add(ModManifest.builder().id("patch").master("base").build())
                .add(ModManifest.builder().id("base").build());
        ModProbe.bind(order);
        Json.Obj invalid = data("mod.validate");
        assertFalse(invalid.bool("ok"));
        assertEquals(1L, invalid.lng("errors"));
        Json.Obj diagnostic = (Json.Obj) invalid.arr("diagnostics").get(0);
        assertEquals("load-order", diagnostic.str("code"));
        assertEquals("error", diagnostic.str("severity"));
        assertEquals("patch", diagnostic.str("mod"));
        assertTrue(diagnostic.str("message").contains("before dependency"));

        ModProbe.bind(new ModHost().add(ModManifest.builder().id("patch").master("Morrowind.esm").build()));
        Json.Obj missing = data("mod.validate");
        assertFalse(missing.bool("ok"));
        Json.Obj missingDiagnostic = (Json.Obj) missing.arr("diagnostics").get(0);
        assertEquals("missing-dependency", missingDiagnostic.str("code"));
        assertTrue(missingDiagnostic.str("message").contains("not loaded"));
        assertEquals("Morrowind.esm", ((Json.Str) missingDiagnostic.arr("related").get(0)).value());
    }

    private static Json.Obj data(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = HeadlessCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8));
        String text = out.toString(StandardCharsets.UTF_8).trim();
        Json.Obj root = (Json.Obj) Json.parse(text);
        assertEquals(0, code, text);
        assertTrue(root.bool("ok"), text);
        return root.obj("data");
    }

    /** Stand-in for a game archive plugin. The engine does not read BSA bytes. */
    private static final class ArchiveSource implements VfsSource {
        private final MemoryVfsSource memory;

        private ArchiveSource(String id, String name) {
            memory = new MemoryVfsSource(id, name);
        }

        private ArchiveSource putText(String path, String text) {
            memory.putText(path, text);
            return this;
        }

        @Override
        public String id() {
            return memory.id();
        }

        @Override
        public String displayName() {
            return memory.displayName();
        }

        @Override
        public String type() {
            return "bsa";
        }

        @Override
        public List<String> list() {
            return memory.list();
        }

        @Override
        public boolean exists(String path) {
            return memory.exists(path);
        }

        @Override
        public InputStream open(String path) {
            return memory.open(path);
        }

        @Override
        public byte[] read(String path) {
            return memory.read(path);
        }

        @Override
        public void close() {
            memory.close();
        }
    }
}
