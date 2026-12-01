package io.github.sosgames.engine.mod;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;

import java.util.List;

public final class ModConsoleModule implements ConsoleModule {
    @Override
    public String id() {
        return "engine-mod";
    }

    @Override
    public int order() {
        return 16;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new ListCommand());
        registry.register(new ResolveCommand());
        registry.register(new ConflictsCommand());
        registry.register(new ValidateCommand());
    }

    static Json.Obj list(ModHost host) {
        Json.Arr mods = Json.arr();
        Json.Arr layers = Json.arr();
        if (host != null) {
            List<ModEntry> entries = host.mods();
            for (int i = 0; i < entries.size(); i++) {
                mods.add(mod(i, entries.get(i)));
            }
            int order = 0;
            List<VfsSource> bases = host.bases();
            for (int i = 0; i < bases.size(); i++) {
                layers.add(layer(order++, "base", "", true, bases.get(i)));
            }
            for (int i = 0; i < entries.size(); i++) {
                ModEntry entry = entries.get(i);
                if (!entry.manifest().enabled()) {
                    continue;
                }
                List<VfsSource> sources = entry.sources();
                for (int s = 0; s < sources.size(); s++) {
                    layers.add(layer(order++, "mod", entry.manifest().id(), true, sources.get(s)));
                }
            }
        }
        return Json.obj()
                .put("bound", host != null)
                .put("mods", mods)
                .put("layers", layers);
    }

    static Json.Obj resolve(ModHost host, String path) {
        if (host == null) {
            VfsPaths.Normal normal = VfsPaths.normalize(path);
            return missing(false, path, normal.key());
        }
        VfsHit hit = host.vfs().resolve(path);
        if (hit == null) {
            return missing(true, path, VfsPaths.key(path));
        }
        return Json.obj()
                .put("bound", true)
                .put("found", true)
                .put("path", path)
                .put("key", hit.key())
                .put("originalPath", hit.path())
                .put("sourceId", hit.sourceId())
                .put("sourceName", hit.sourceName())
                .put("sourceType", hit.sourceType())
                .put("shadowed", shadows(hit.shadowed()));
    }

    static Json.Obj conflicts(ModHost host) {
        Json.Arr list = Json.arr();
        if (host != null) {
            List<VfsHit> hits = host.vfs().conflicts();
            for (int i = 0; i < hits.size(); i++) {
                VfsHit hit = hits.get(i);
                list.add(Json.obj()
                        .put("key", hit.key())
                        .put("path", hit.path())
                        .put("sourceId", hit.sourceId())
                        .put("sourceName", hit.sourceName())
                        .put("sourceType", hit.sourceType())
                        .put("shadowed", shadows(hit.shadowed())));
            }
        }
        return Json.obj()
                .put("bound", host != null)
                .put("conflicts", list);
    }

    static Json.Obj validate(ModHost host) {
        if (host == null) {
            return Json.obj()
                    .put("bound", false)
                    .put("ok", true)
                    .put("errors", 0)
                    .put("warnings", 0)
                    .put("order", Json.arr())
                    .put("diagnostics", Json.arr());
        }
        LoadReport report = host.validate();
        Json.Arr diagnostics = Json.arr();
        for (int i = 0; i < report.diagnostics().size(); i++) {
            ModDiagnostic diagnostic = report.diagnostics().get(i);
            Json.Arr related = Json.arr();
            for (int r = 0; r < diagnostic.related().size(); r++) {
                related.add(diagnostic.related().get(r));
            }
            diagnostics.add(Json.obj()
                    .put("severity", diagnostic.severity())
                    .put("code", diagnostic.code())
                    .put("mod", diagnostic.mod())
                    .put("message", diagnostic.message())
                    .put("related", related));
        }
        Json.Arr order = Json.arr();
        for (int i = 0; i < report.order().size(); i++) {
            order.add(report.order().get(i));
        }
        return Json.obj()
                .put("bound", true)
                .put("ok", report.ok())
                .put("errors", report.errors().size())
                .put("warnings", report.warnings().size())
                .put("order", order)
                .put("diagnostics", diagnostics);
    }

    private static Json.Obj mod(int order, ModEntry entry) {
        ModManifest manifest = entry.manifest();
        Json.Arr dependencies = Json.arr();
        for (int i = 0; i < manifest.dependencies().size(); i++) {
            dependencies.add(manifest.dependencies().get(i));
        }
        Json.Arr scripts = Json.arr();
        for (int i = 0; i < manifest.scripts().size(); i++) {
            scripts.add(manifest.scripts().get(i));
        }
        Json.Arr sources = Json.arr();
        for (int i = 0; i < entry.sources().size(); i++) {
            VfsSource source = entry.sources().get(i);
            sources.add(Json.obj()
                    .put("id", source.id())
                    .put("name", source.displayName())
                    .put("type", source.type()));
        }
        return Json.obj()
                .put("order", order)
                .put("id", manifest.id())
                .put("name", manifest.name())
                .put("version", manifest.version())
                .put("enabled", manifest.enabled())
                .put("dependencies", dependencies)
                .put("scripts", scripts)
                .put("sources", sources);
    }

    private static Json.Obj layer(int order, String role, String mod, boolean enabled, VfsSource source) {
        return Json.obj()
                .put("order", order)
                .put("role", role)
                .put("mod", mod)
                .put("enabled", enabled)
                .put("sourceId", source.id())
                .put("sourceName", source.displayName())
                .put("sourceType", source.type());
    }

    private static Json.Arr shadows(List<VfsShadow> shadowed) {
        Json.Arr arr = Json.arr();
        for (int i = 0; i < shadowed.size(); i++) {
            VfsShadow shadow = shadowed.get(i);
            arr.add(Json.obj()
                    .put("sourceId", shadow.sourceId())
                    .put("sourceName", shadow.sourceName())
                    .put("sourceType", shadow.sourceType())
                    .put("path", shadow.path()));
        }
        return arr;
    }

    private static Json.Obj missing(boolean bound, String path, String key) {
        return Json.obj()
                .put("bound", bound)
                .put("found", false)
                .put("path", path)
                .put("key", key)
                .put("originalPath", "")
                .put("sourceId", "")
                .put("sourceName", "")
                .put("sourceType", "")
                .put("shadowed", Json.arr());
    }

    private static final class ListCommand implements Command {
        @Override
        public String name() {
            return "mod.list";
        }

        @Override
        public String description() {
            return "Mounted layers and mods in load order";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(list(ModProbe.host()));
        }
    }

    private static final class ResolveCommand implements Command {
        @Override
        public String name() {
            return "mod.resolve";
        }

        @Override
        public String description() {
            return "Winning source and shadowed layers for a path";
        }

        @Override
        public CommandResult execute(List<String> args) {
            String path = String.join(" ", args).trim();
            if (path.isEmpty()) {
                return CommandResult.fail("missing path");
            }
            return CommandResult.ok(resolve(ModProbe.host(), path));
        }
    }

    private static final class ConflictsCommand implements Command {
        @Override
        public String name() {
            return "mod.conflicts";
        }

        @Override
        public String description() {
            return "Paths provided by more than one source";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(conflicts(ModProbe.host()));
        }
    }

    private static final class ValidateCommand implements Command {
        @Override
        public String name() {
            return "mod.validate";
        }

        @Override
        public String description() {
            return "Dependency, master, and load-order diagnostics";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(validate(ModProbe.host()));
        }
    }
}
