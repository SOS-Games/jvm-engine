package io.github.sosgames.engine.mod;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoadOrderTest {
    @Test
    void parsesJsonAndBuildsManifests() {
        String json = """
                {
                  "id": "Town.esp",
                  "name": "Town Tweaks",
                  "version": "1.2.0",
                  "masters": ["Morrowind.esm"],
                  "dependencies": ["base", "Morrowind.esm"],
                  "scripts": ["scripts/town.lua", "scripts\\\\extra.lua"],
                  "scriptRoot": "scripts",
                  "enabled": false
                }
                """;
        ModManifest parsed = ModManifest.parse(json);
        assertEquals("Town.esp", parsed.id());
        assertEquals("Town Tweaks", parsed.name());
        assertEquals("1.2.0", parsed.version());
        assertEquals(List.of("Morrowind.esm", "base"), parsed.dependencies());
        assertEquals(List.of("scripts/town.lua", "scripts/extra.lua"), parsed.scripts());
        assertEquals("scripts", parsed.scriptRoot());
        assertFalse(parsed.enabled());
        assertTrue(ModManifest.sameId("Morrowind.esm", "morrowind.esm"));

        MemoryVfsSource source = new MemoryVfsSource("town", "Town").putText("mod.json", json);
        assertEquals(parsed.id(), ModManifest.read(source).id());
        assertThrows(VfsException.class, () -> ModManifest.read(new MemoryVfsSource("empty", "Empty")));

        ModManifest built = ModManifest.builder()
                .id("Town.esp")
                .name("Town Tweaks")
                .master("Morrowind.esm")
                .dependency("base")
                .script("scripts/town.lua")
                .build();
        assertEquals(List.of("Morrowind.esm", "base"), built.dependencies());
        assertEquals("0", built.version());
        assertTrue(built.enabled());

        assertThrows(IllegalArgumentException.class, () -> ModManifest.builder().build());
        assertThrows(IllegalArgumentException.class, () -> ModManifest.parse("[]"));
        assertThrows(IllegalArgumentException.class, () -> ModManifest.parse("{\"name\":\"x\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModManifest.parse("{\"id\":\"x\",\"dependencies\":\"base\"}"));
        assertThrows(IllegalArgumentException.class, () -> ModManifest.builder().id("..\\evil").build());
        assertThrows(IllegalArgumentException.class, () -> ModManifest.builder().id("ok").script("../x.lua").build());
    }

    @Test
    void reportsMissingDisabledMastersCyclesAndLoadOrder() {
        LoadReport missing = LoadOrder.validate(List.of(mod("patch", "Morrowind.esm")));
        assertFalse(missing.ok());
        assertEquals("missing-dependency", missing.errors().get(0).code());
        assertTrue(missing.errors().get(0).message().contains("not loaded"));
        assertEquals(List.of("Morrowind.esm"), missing.errors().get(0).related());
        assertTrue(LoadOrder.sort(List.of(mod("patch", "Morrowind.esm"))).order().isEmpty());

        ModManifest disabled = ModManifest.builder().id("Morrowind.esm").enabled(false).build();
        LoadReport disabledDep = LoadOrder.validate(List.of(disabled, mod("patch", "morrowind.esm")));
        assertFalse(disabledDep.ok());
        assertTrue(disabledDep.errors().get(0).message().contains("disabled"));

        LoadReport cycle = LoadOrder.validate(List.of(mod("a", "b"), mod("b", "a")));
        assertTrue(codes(cycle).contains("cycle"), cycle.diagnostics().toString());
        assertTrue(message(cycle, "cycle").contains("a -> b -> a"));

        LoadReport self = LoadOrder.validate(List.of(mod("a", "a")));
        assertTrue(message(self, "cycle").contains("a -> a"));

        LoadReport order = LoadOrder.validate(List.of(mod("patch", "base"), mod("base")));
        assertFalse(order.ok());
        assertEquals(List.of("load-order"), codes(order));
        assertTrue(message(order, "load-order").contains("before dependency 'base'"));

        LoadReport valid = LoadOrder.validate(List.of(
                ModManifest.builder().id("Morrowind.ESM").build(),
                mod("patch", "morrowind.esm")));
        assertTrue(valid.ok());
        assertEquals(List.of("Morrowind.ESM", "patch"), valid.order());

        LoadReport duplicates = LoadOrder.validate(List.of(
                ModManifest.builder().id("Foo").build(),
                ModManifest.builder().id("foo").build()));
        assertEquals("duplicate-id", duplicates.errors().get(0).code());
        assertTrue(LoadOrder.sort(List.of(
                ModManifest.builder().id("Foo").build(),
                ModManifest.builder().id("foo").build())).order().isEmpty());
    }

    @Test
    void topologicalSortIsStableAndSortInPlaceKeepsDisabledMods() {
        List<ModManifest> mods = List.of(
                ModManifest.builder().id("c").build(),
                ModManifest.builder().id("a").build(),
                mod("b", "a"),
                mod("patch", "base", "lib"),
                ModManifest.builder().id("lib").build(),
                ModManifest.builder().id("base").build());
        assertEquals(List.of("c", "a", "b", "lib", "base", "patch"), LoadOrder.sort(mods).order());

        ModHost host = new ModHost()
                .add(ModManifest.builder().id("note").enabled(false).build())
                .add(mod("patch", "base"), new MemoryVfsSource("patch", "Patch").putText("a.txt", "p"))
                .add(ModManifest.builder().id("base").build(), new MemoryVfsSource("base", "Base").putText("a.txt", "b"));
        assertFalse(host.validate().ok());
        assertEquals("b", text(host.vfs().read("a.txt")));

        LoadReport sorted = host.sortInPlace();
        assertTrue(sorted.ok());
        assertEquals(List.of("base", "patch", "note"), host.manifests().stream().map(ModManifest::id).toList());
        assertTrue(host.validate().ok());
        assertEquals("p", text(host.vfs().read("a.txt")));

        ModHost broken = new ModHost().add(mod("patch", "missing"));
        assertFalse(broken.sortInPlace().ok());
        assertEquals(List.of("patch"), broken.manifests().stream().map(ModManifest::id).toList());

        MemoryVfsSource off = new MemoryVfsSource("off", "Off").putText("hidden.txt", "no");
        ModHost skipped = new ModHost().add(ModManifest.builder().id("off").enabled(false).build(), off);
        assertFalse(skipped.vfs().exists("hidden.txt"));
    }

    @Test
    void threeCycleIsReported() {
        LoadReport report = LoadOrder.validate(List.of(mod("a", "b"), mod("b", "c"), mod("c", "a")));
        assertTrue(message(report, "cycle").contains("->"));
        assertTrue(LoadOrder.sort(List.of(mod("a", "b"), mod("b", "c"), mod("c", "a"))).order().isEmpty());
    }

    private static ModManifest mod(String id, String... dependencies) {
        ModManifest.Builder builder = ModManifest.builder().id(id);
        for (String dependency : dependencies) {
            builder.dependency(dependency);
        }
        return builder.build();
    }

    private static List<String> codes(LoadReport report) {
        return report.diagnostics().stream().map(ModDiagnostic::code).toList();
    }

    private static String message(LoadReport report, String code) {
        return report.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code().equals(code))
                .map(ModDiagnostic::message)
                .findFirst()
                .orElse("");
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
