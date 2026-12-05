# engine-mod

Package `io.github.sosgames.engine.mod`. Depends on `engine-core`, `engine-console`, and `engine-lua`. 2D-safe. No dependency on `engine-gl`, `engine-3d`, `engine-physics`, or libGDX graphics classes. Headless.

This module loads mods and stacks their files. It does not parse Bethesda archives or `openmw.cfg`. A game that wants those formats implements `VfsSource` and builds a `ModManifest` itself. Content packs stay in the game repo.

## Types

- `VfsSource` — one read-only layer. `id`, `displayName`, `type`, `list`, `exists`, `open`, `read`, `close`.
- `VfsPaths` — normalization. `Normal.key` is the case-folded lookup. `Normal.path` keeps the caller's casing.
- `DirectoryVfsSource` — a directory tree. Symbolic links are not followed. The real path must stay under the root. The unit test that places a link outside the root is skipped when `Files.createSymbolicLink` is denied. On Windows that call needs Developer Mode or an elevated (admin) process.
- `ZipVfsSource` — a read-only `.zip`. An entry that fails normalization rejects the archive.
- `MemoryVfsSource` — an in-memory map. Tests and synthetic mods use this.
- `LayeredVfs` — ordered mounts. A later source overrides an earlier one on the same key. `resolve` returns the winner and the shadowed layers, earliest first. `conflicts` is every path with more than one provider.
- `ModManifest` — `id`, `name`, `version`, `dependencies` (masters are the same set), `scripts`, optional `scriptRoot`, `enabled`. `parse` reads JSON. `builder` is what a game uses when the load order comes from another file. `read` loads `mod.json` from a source.
- `ModHost` — base sources, then mods. `vfs` mounts bases first and then each enabled mod's sources. `validate` and `sortInPlace` use `LoadOrder`.
- `LoadOrder` / `LoadReport` / `ModDiagnostic` — missing dependencies, disabled masters, cycles, load-order violations, and a stable topological sort.
- `VfsScriptResolver` — `engine-lua` `require` backed by a `LayeredVfs`.
- `ModScripts` — runs enabled entry scripts in load order, one sandboxed environment per mod.
- `ModProbe` — host the console reads. `bind(null)` clears it.

## Path rules

`VfsPaths.normalize` is the only path rule. Sources and `LayeredVfs` both use it.

- `\` becomes `/`.
- Leading and trailing slashes drop. A leading slash is the virtual root, not the operating-system root.
- Repeated slashes collapse.
- A `.` or `..` segment is rejected. It is not resolved.
- A `:` in a segment is rejected (`C:/...`).
- Lookup uses `Locale.ROOT` lower case. The winning source's original spelling is kept on `VfsHit.path`.
- Inside one source, two paths that fold together: the later add wins. `list` returns one path.

`Textures\Foo.DDS` and `textures/foo.dds` are the same file. `foo/../../secret` throws.

## Layering

Mount order is priority. The last mount wins. That matches OpenMW: `fallback-archive=` and earlier `data=` lose to loose files and later mods when the game mounts them later.

`ModHost` mounts:

1. `addBase` sources, in call order.
2. Each enabled mod, in list order. A mod may pass several sources. Within the mod, the later source wins (loose directory after that mod's archive).

Disabled mods stay in the list and contribute no files. `sortInPlace` reorders enabled mods so dependencies come first and moves disabled mods after them. It leaves the list unchanged when a dependency is missing, an id is duplicated, or the graph has a cycle. A load-order violation is what the sort fixes.

`jvm-mw` chooses the mount order. This module does not know BSA or ESM layout.

```java
ModHost host = new ModHost();
// fallback-archive= and earlier data= archives, lowest priority first
host.addBase(new DirectoryVfsSource("morrowind-data", "Data Files", dataDir));
host.add(ModManifest.builder().id("Morrowind.esm").name("Morrowind.esm").build(),
        bsaSource);
host.add(ModManifest.builder()
                .id("Town Tweaks.esp")
                .master("Morrowind.esm")
                .script("scripts/town.lua")
                .build(),
        townLooseDir);
if (!host.validate().ok()) {
    // LoadReport.diagnostics(): missing-dependency, cycle, load-order, duplicate-id
}
ModProbe.bind(host);
```

A `.bsa` plugin lives in `jvm-mw`, not here:

```java
public final class BsaVfsSource implements VfsSource {
    public String type() {
        return "bsa";
    }
    // list / exists / open / read decode the archive.
    // Return forward-slash paths. VfsPaths rejects ".." if a name is hostile.
}
```

`openmw.cfg` is also parsed in `jvm-mw`. Turn each `content=` line into `ModManifest.builder().id(name).master(...)`. Ids compare case-insensitively, so `Morrowind.esm` satisfies a master written `morrowind.esm`.

`mod.json` is the generic manifest when a game does not have its own list:

```json
{
  "id": "town-tweaks",
  "name": "Town Tweaks",
  "version": "1.2.0",
  "masters": ["base"],
  "dependencies": ["other"],
  "scripts": ["scripts/main.lua"],
  "scriptRoot": "scripts",
  "enabled": true
}
```

`masters` and `dependencies` merge into one required list, masters first. Unknown keys are ignored. There is no version solver.

## Lua

`ModScripts.run(host, lua)` sets the host resolver, then loads each enabled mod's scripts.

- One `LuaHost` environment per mod. Entry scripts of that mod share globals. Another mod does not.
- The script body is the winning VFS file, so a later mod can replace `scripts/boot.lua` before it runs.
- `require` searches the shared prefix first (`scripts` unless the caller passes another one), then each enabled `scriptRoot` from last to first. A root of `scripts` plus `lib` reads `scripts/lib.lua`. The layered VFS still decides which mod's bytes win for that path.
- `onInit` runs once per mod after its entries, when that global exists.
- `ScriptPaths` still rejects `..`, a leading `/`, a `:`, and backslashes before the resolver sees them. `VfsScriptResolver` normalizes again and will not leave its root.
- The sandbox is the `engine-lua` sandbox: no `io`, `debug`, `dofile`, `loadfile`, `luajava`, or `os.execute`. The instruction budget still applies.

```java
LuaHost lua = new LuaHost();
lua.setOutput(LuaOutput.discard());
List<ModRun> runs = ModScripts.run(host, lua);
```

A mod with no `scripts` is skipped. A missing entry throws `VfsException` and stops the sequence. Scripts that already loaded stay on the host.

## Commands

`ModProbe.bind(host)` selects the host. Unbound commands stay `"ok": true` with `bound: false`. `mod.resolve` with no path fails the command. A `..` path fails the command. A missing file is `"ok": true` and `found: false`. Dependency problems do not fail `mod.validate`; `data.ok` is false and `diagnostics` explains them.

| Command | Data |
| --- | --- |
| `mod.list` | `mods[]` in list order (`id`, `name`, `version`, `enabled`, `dependencies`, `scripts`, `sources[]`) and `layers[]` in mount order (`role` `base` or `mod`, `sourceId`, `sourceName`, `sourceType`). Disabled mods are not layers. |
| `mod.resolve <path>` | `found`, `key`, `originalPath`, winner `sourceId` / `sourceName` / `sourceType`, `shadowed[]` |
| `mod.conflicts` | `conflicts[]` with the same winner and `shadowed` fields |
| `mod.validate` | `ok`, `errors`, `warnings`, `order[]`, `diagnostics[]` of `{severity, code, mod, message, related}` |

Codes: `missing-dependency`, `duplicate-id`, `cycle`, `load-order`.

```bash
./gradlew :engine-console:run --args="mod.list"
./gradlew :engine-console:run --args="mod.validate"
```

With nothing bound, `mod.list` prints `bound: false` and empty arrays.

## Hot path

Mounting, `require`, manifest parsing, and the console allocate. Do not call them from a draw or fixed tick. Read assets through `open` when the file is large; `read` loads the whole byte array.
