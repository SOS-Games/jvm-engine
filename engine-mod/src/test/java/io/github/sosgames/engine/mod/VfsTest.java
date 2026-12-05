package io.github.sosgames.engine.mod;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VfsTest {
    @TempDir
    Path temp;

    @Test
    void normalizesCaseSlashesAndRejectsTraversal() {
        VfsPaths.Normal windows = VfsPaths.normalize("\\Textures\\Foo.DDS\\");
        VfsPaths.Normal unix = VfsPaths.normalize("textures/foo.dds");
        assertEquals(windows.key(), unix.key());
        assertEquals("textures/foo.dds", windows.key());
        assertEquals("Textures/Foo.DDS", windows.path());
        assertEquals("textures/foo.dds", unix.path());
        assertEquals("textures/foo.dds", VfsPaths.normalize("textures//foo.dds").path());
        assertEquals("safe.txt", VfsPaths.normalize("/safe.txt").path());

        assertThrows(IllegalArgumentException.class, () -> VfsPaths.normalize(".."));
        assertThrows(IllegalArgumentException.class, () -> VfsPaths.normalize("foo/../../secret"));
        assertThrows(IllegalArgumentException.class, () -> VfsPaths.normalize("textures/./foo.dds"));
        assertThrows(IllegalArgumentException.class, () -> VfsPaths.normalize("C:/secret"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> VfsPaths.normalize("a/../b"))
                .getMessage().contains("escapes"));
    }

    @Test
    void laterLayersOverrideAndKeepTheWinnerPath() throws IOException {
        Path root = temp.resolve("data");
        Files.createDirectories(root.resolve("Meshes"));
        Files.writeString(root.resolve("Meshes/Door.NIF"), "dir");
        Files.writeString(root.resolve("readme.txt"), "readme");
        DirectoryVfsSource directory = new DirectoryVfsSource("data-dir", "Data Files", root);

        Path archive = zip(temp.resolve("meshes.zip"), Map.of("meshes/door.nif", "zip"));
        ZipVfsSource zip = new ZipVfsSource("meshes-zip", "Meshes.zip", archive);

        MemoryVfsSource memory = new MemoryVfsSource("patch", "Patch")
                .putText("Meshes/door.nif", "mem")
                .putText("scripts/only-mem.lua", "return 1");

        ArchiveSource bsa = new ArchiveSource("morrowind-bsa", "Morrowind.bsa")
                .putText("meshes\\Door.NIF", "bsa");

        try (LayeredVfs vfs = new LayeredVfs()
                .mount(directory)
                .mount(zip)
                .mount(memory)
                .mount(bsa)) {
            assertEquals("bsa", text(vfs.read("MESHES\\door.nif")));
            assertEquals("readme", text(vfs.read("/readme.txt")));
            assertEquals("return 1", text(vfs.read("scripts/only-mem.lua")));

            VfsHit hit = vfs.resolve("meshes/door.nif");
            assertEquals("meshes/door.nif", hit.key());
            assertEquals("meshes/Door.NIF", hit.path());
            assertEquals("morrowind-bsa", hit.sourceId());
            assertEquals("bsa", hit.sourceType());
            assertEquals(List.of("data-dir", "meshes-zip", "patch"),
                    hit.shadowed().stream().map(VfsShadow::sourceId).toList());
            assertEquals("Meshes/Door.NIF", hit.shadowed().get(0).path());
            assertEquals("meshes/door.nif", hit.shadowed().get(1).path());
            assertEquals("Meshes/door.nif", hit.shadowed().get(2).path());
            assertEquals("directory", hit.shadowed().get(0).sourceType());
            assertEquals("zip", hit.shadowed().get(1).sourceType());
            assertEquals("memory", hit.shadowed().get(2).sourceType());

            assertEquals(1, vfs.conflicts().size());
            assertEquals(hit.key(), vfs.conflicts().get(0).key());
            assertNull(vfs.resolve("missing.txt"));
            assertFalse(vfs.exists("missing.txt"));
            assertThrows(VfsException.class, () -> vfs.read("missing.txt"));
            assertThrows(IllegalArgumentException.class, () -> vfs.exists("../secret"));
            assertThrows(IllegalArgumentException.class, () -> vfs.read("meshes/../../etc/passwd"));
            assertTrue(vfs.list().contains("readme.txt"));
            assertTrue(vfs.list().contains("meshes/Door.NIF"));
        }
    }

    @Test
    void directoryIsCaseInsensitiveAndDoesNotEscape() throws IOException {
        Path root = temp.resolve("root");
        Files.createDirectories(root.resolve("Textures"));
        Files.writeString(root.resolve("Textures/Foo.DDS"), "dds");
        Files.writeString(root.resolve("safe.txt"), "safe");
        Files.writeString(root.resolve("A.txt"), "upper");
        Files.writeString(root.resolve("a.txt"), "lower");

        DirectoryVfsSource source = DirectoryVfsSource.open(root);
        assertEquals("dds", text(source.read("textures\\foo.dds")));
        assertEquals("Textures/Foo.DDS", source.list().stream()
                .filter(path -> path.toLowerCase().endsWith("foo.dds"))
                .findFirst()
                .orElseThrow());
        assertEquals("safe", text(source.read("/safe.txt")));
        assertFalse(source.exists("/etc/passwd"));
        assertEquals("lower", text(source.read("A.TXT")));
        List<String> folded = source.list().stream().filter(path -> path.equalsIgnoreCase("a.txt")).toList();
        // A case-insensitive disk keeps one directory entry, so the later spelling is not a second file.
        if (Files.isSameFile(root.resolve("A.txt"), root.resolve("a.txt"))) {
            assertEquals(1, folded.size());
        } else {
            assertEquals(List.of("a.txt"), folded);
        }
        assertThrows(IllegalArgumentException.class, () -> source.open("foo/../../secret"));
        assertThrows(IllegalArgumentException.class, () -> source.exists("..\\outside.txt"));

        Path file = temp.resolve("not-a-dir.txt");
        Files.writeString(file, "x");
        assertThrows(VfsException.class, () -> new DirectoryVfsSource("bad", "bad", file));
        assertThrows(VfsException.class, () -> DirectoryVfsSource.open(temp.resolve("missing")));

        source.close();
        assertThrows(VfsException.class, () -> source.read("safe.txt"));
    }

    @Test
    void symlinkOutsideTheRootIsNotListed() throws IOException {
        Path root = temp.resolve("linked");
        Files.createDirectories(root);
        Path outside = temp.resolve("outside.txt");
        Files.writeString(outside, "secret");
        try {
            Files.createSymbolicLink(root.resolve("leak"), outside);
        } catch (FileSystemException | UnsupportedOperationException ex) {
            // FileSystemException includes AccessDeniedException.
            Assumptions.abort("symlink check needs Windows Developer Mode or admin rights: " + ex.getClass().getSimpleName());
        }

        DirectoryVfsSource source = DirectoryVfsSource.open(root);
        assertFalse(source.exists("leak"));
        assertFalse(source.list().contains("leak"));
        source.close();
    }

    @Test
    void zipRejectsParentEntriesAndReadsBackslashNames() throws IOException {
        Path slipped = zip(temp.resolve("slip.zip"), Map.of("../evil.txt", "nope"));
        assertThrows(IllegalArgumentException.class, () -> new ZipVfsSource("slip", "slip", slipped));

        Path nested = zip(temp.resolve("nested.zip"), Map.of("foo/../../evil.txt", "nope"));
        assertThrows(IllegalArgumentException.class, () -> ZipVfsSource.open(nested));

        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("Textures\\Foo.DDS", "zip");
        entries.put("docs/", "");
        Path archive = zip(temp.resolve("windows.zip"), entries);
        try (ZipVfsSource source = new ZipVfsSource("windows-zip", "Windows.zip", archive)) {
            assertEquals("zip", text(source.read("textures/foo.dds")));
            assertEquals(List.of("Textures/Foo.DDS"), source.list());
            try (InputStream in = source.open("TEXTURES\\FOO.DDS")) {
                assertEquals("zip", text(in.readAllBytes()));
            }
        }
    }

    @Test
    void memoryReplacesCaseDuplicatesAndViewCloseDoesNotCloseSources() {
        MemoryVfsSource memory = new MemoryVfsSource("mem", "Mem")
                .putText("Foo.txt", "first")
                .putText("foo.txt", "second");
        assertEquals("second", text(memory.read("FOO.TXT")));
        assertEquals(List.of("foo.txt"), memory.list());
        assertThrows(IllegalArgumentException.class, () -> memory.putText("../x", "no"));

        ModHost host = new ModHost().addBase(memory);
        LayeredVfs view = host.vfs();
        view.close();
        assertEquals("second", text(host.vfs().read("foo.txt")));
        host.close();
        assertThrows(VfsException.class, () -> memory.read("foo.txt"));
        assertThrows(VfsException.class, () -> host.vfs());
    }

    private static Path zip(Path file, Map<String, String> entries) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                out.putNextEntry(zipEntry);
                if (!zipEntry.isDirectory()) {
                    out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                }
                out.closeEntry();
            }
        }
        return file;
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /** Stand-in for a game archive plugin such as a Morrowind BSA reader. */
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
