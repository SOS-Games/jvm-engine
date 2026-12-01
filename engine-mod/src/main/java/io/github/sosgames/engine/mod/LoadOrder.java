package io.github.sosgames.engine.mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks a load order and can produce a stable topological order.
 * Among mods whose dependencies are already placed, the earlier mod in the
 * input list stays earlier. Ids compare with {@link ModManifest#fold(String)}.
 */
public final class LoadOrder {
    private LoadOrder() {
    }

    /**
     * Reports duplicate ids, missing or disabled dependencies, cycles, and
     * mods that appear before a dependency. {@link LoadReport#order()} is the
     * enabled ids in the order that was checked.
     */
    public static LoadReport validate(List<ModManifest> mods) {
        ArrayList<ModDiagnostic> diagnostics = new ArrayList<>();
        List<ModManifest> enabled = distinct(mods, diagnostics);
        if (enabled == null) {
            return new LoadReport(diagnostics, List.of());
        }
        Map<String, ModManifest> enabledById = index(enabled);
        Map<String, ModManifest> allById = index(mods);
        missing(enabled, enabledById, allById, diagnostics);
        List<String> cycle = cycle(graph(enabled, enabledById), enabled, enabledById);
        if (cycle != null) {
            diagnostics.add(cycleDiagnostic(cycle));
        }
        order(enabled, enabledById, diagnostics);
        return new LoadReport(diagnostics, ids(enabled));
    }

    /**
     * Enabled mods in dependency order, preserving input order when both orders
     * are valid. {@link LoadReport#order()} is empty when a dependency is missing,
     * an id is duplicated, or the graph has a cycle.
     */
    public static LoadReport sort(List<ModManifest> mods) {
        ArrayList<ModDiagnostic> diagnostics = new ArrayList<>();
        List<ModManifest> enabled = distinct(mods, diagnostics);
        if (enabled == null) {
            return new LoadReport(diagnostics, List.of());
        }
        Map<String, ModManifest> enabledById = index(enabled);
        Map<String, ModManifest> allById = index(mods);
        if (missing(enabled, enabledById, allById, diagnostics)) {
            return new LoadReport(diagnostics, List.of());
        }
        List<ModManifest> sorted = kahn(enabled, enabledById, diagnostics);
        if (sorted == null) {
            return new LoadReport(diagnostics, List.of());
        }
        return new LoadReport(diagnostics, ids(sorted));
    }

    private static List<ModManifest> distinct(List<ModManifest> mods, List<ModDiagnostic> diagnostics) {
        if (mods == null) {
            throw new IllegalArgumentException("mods");
        }
        LinkedHashMap<String, ModManifest> seen = new LinkedHashMap<>();
        boolean duplicate = false;
        for (int i = 0; i < mods.size(); i++) {
            ModManifest mod = mods.get(i);
            if (mod == null) {
                throw new IllegalArgumentException("manifest");
            }
            ModManifest prior = seen.putIfAbsent(mod.fold(), mod);
            if (prior != null) {
                duplicate = true;
                diagnostics.add(ModDiagnostic.error(
                        "duplicate-id",
                        mod.id(),
                        "mod '" + mod.id() + "' duplicates '" + prior.id() + "'",
                        List.of(prior.id())));
            }
        }
        if (duplicate) {
            return null;
        }
        ArrayList<ModManifest> enabled = new ArrayList<>();
        for (int i = 0; i < mods.size(); i++) {
            if (mods.get(i).enabled()) {
                enabled.add(mods.get(i));
            }
        }
        return enabled;
    }

    private static Map<String, ModManifest> index(List<ModManifest> mods) {
        LinkedHashMap<String, ModManifest> byId = new LinkedHashMap<>();
        for (int i = 0; i < mods.size(); i++) {
            ModManifest mod = mods.get(i);
            byId.putIfAbsent(mod.fold(), mod);
        }
        return byId;
    }

    private static boolean missing(
            List<ModManifest> enabled,
            Map<String, ModManifest> enabledById,
            Map<String, ModManifest> allById,
            List<ModDiagnostic> diagnostics) {
        boolean missing = false;
        for (int i = 0; i < enabled.size(); i++) {
            ModManifest mod = enabled.get(i);
            for (int d = 0; d < mod.dependencies().size(); d++) {
                String dependency = mod.dependencies().get(d);
                String key = ModManifest.fold(dependency);
                if (enabledById.containsKey(key)) {
                    continue;
                }
                missing = true;
                ModManifest disabled = allById.get(key);
                if (disabled != null && !disabled.enabled()) {
                    diagnostics.add(ModDiagnostic.error(
                            "missing-dependency",
                            mod.id(),
                            "dependency '" + dependency + "' is disabled",
                            List.of(dependency)));
                } else {
                    diagnostics.add(ModDiagnostic.error(
                            "missing-dependency",
                            mod.id(),
                            "dependency '" + dependency + "' is not loaded",
                            List.of(dependency)));
                }
            }
        }
        return missing;
    }

    private static void order(
            List<ModManifest> enabled,
            Map<String, ModManifest> enabledById,
            List<ModDiagnostic> diagnostics) {
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < enabled.size(); i++) {
            ModManifest mod = enabled.get(i);
            for (int d = 0; d < mod.dependencies().size(); d++) {
                String dependency = mod.dependencies().get(d);
                String key = ModManifest.fold(dependency);
                if (!enabledById.containsKey(key) || key.equals(mod.fold()) || seen.contains(key)) {
                    continue;
                }
                diagnostics.add(ModDiagnostic.error(
                        "load-order",
                        mod.id(),
                        "mod '" + mod.id() + "' is loaded before dependency '" + dependency + "'",
                        List.of(dependency)));
            }
            seen.add(mod.fold());
        }
    }

    private static Map<String, List<String>> graph(List<ModManifest> enabled, Map<String, ModManifest> enabledById) {
        LinkedHashMap<String, List<String>> deps = new LinkedHashMap<>();
        for (int i = 0; i < enabled.size(); i++) {
            ModManifest mod = enabled.get(i);
            ArrayList<String> list = new ArrayList<>();
            HashSet<String> unique = new HashSet<>();
            for (int d = 0; d < mod.dependencies().size(); d++) {
                String key = ModManifest.fold(mod.dependencies().get(d));
                if (enabledById.containsKey(key) && unique.add(key)) {
                    list.add(key);
                }
            }
            deps.put(mod.fold(), list);
        }
        return deps;
    }

    private static List<ModManifest> kahn(
            List<ModManifest> enabled,
            Map<String, ModManifest> enabledById,
            List<ModDiagnostic> diagnostics) {
        Map<String, List<String>> deps = graph(enabled, enabledById);
        HashMap<String, Integer> index = new HashMap<>();
        HashMap<String, Integer> indegree = new HashMap<>();
        HashMap<String, List<String>> dependents = new HashMap<>();
        for (int i = 0; i < enabled.size(); i++) {
            String id = enabled.get(i).fold();
            index.put(id, i);
            indegree.put(id, 0);
            dependents.put(id, new ArrayList<>());
        }
        for (int i = 0; i < enabled.size(); i++) {
            String id = enabled.get(i).fold();
            List<String> requirements = deps.get(id);
            for (int d = 0; d < requirements.size(); d++) {
                String requirement = requirements.get(d);
                indegree.merge(id, 1, Integer::sum);
                dependents.get(requirement).add(id);
            }
        }
        ArrayList<String> ready = new ArrayList<>();
        for (int i = 0; i < enabled.size(); i++) {
            String id = enabled.get(i).fold();
            if (indegree.get(id) == 0) {
                ready.add(id);
            }
        }
        ArrayList<ModManifest> sorted = new ArrayList<>();
        while (!ready.isEmpty()) {
            int best = 0;
            for (int i = 1; i < ready.size(); i++) {
                if (index.get(ready.get(i)) < index.get(ready.get(best))) {
                    best = i;
                }
            }
            String id = ready.remove(best);
            sorted.add(enabledById.get(id));
            List<String> children = dependents.get(id);
            for (int i = 0; i < children.size(); i++) {
                int next = indegree.merge(children.get(i), -1, Integer::sum);
                if (next == 0) {
                    ready.add(children.get(i));
                }
            }
        }
        if (sorted.size() != enabled.size()) {
            List<String> found = cycle(deps, enabled, enabledById);
            diagnostics.add(cycleDiagnostic(found == null ? ids(enabled) : found));
            return null;
        }
        return sorted;
    }

    private static List<String> cycle(
            Map<String, List<String>> deps,
            List<ModManifest> enabled,
            Map<String, ModManifest> enabledById) {
        HashMap<String, Integer> color = new HashMap<>();
        ArrayDeque<String> stack = new ArrayDeque<>();
        for (int i = 0; i < enabled.size(); i++) {
            List<String> found = visit(enabled.get(i).fold(), deps, enabledById, color, stack);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static List<String> visit(
            String id,
            Map<String, List<String>> deps,
            Map<String, ModManifest> enabledById,
            Map<String, Integer> color,
            ArrayDeque<String> stack) {
        int state = color.getOrDefault(id, 0);
        if (state == 2) {
            return null;
        }
        if (state == 1) {
            ArrayList<String> loop = new ArrayList<>();
            boolean onCycle = false;
            for (String item : stack) {
                if (item.equals(id)) {
                    onCycle = true;
                }
                if (onCycle) {
                    loop.add(enabledById.get(item).id());
                }
            }
            return loop;
        }
        color.put(id, 1);
        stack.addLast(id);
        List<String> requirements = deps.get(id);
        if (requirements != null) {
            for (int i = 0; i < requirements.size(); i++) {
                List<String> found = visit(requirements.get(i), deps, enabledById, color, stack);
                if (found != null) {
                    return found;
                }
            }
        }
        stack.removeLast();
        color.put(id, 2);
        return null;
    }

    private static ModDiagnostic cycleDiagnostic(List<String> cycle) {
        StringBuilder message = new StringBuilder("cycle: ");
        for (int i = 0; i < cycle.size(); i++) {
            if (i > 0) {
                message.append(" -> ");
            }
            message.append(cycle.get(i));
        }
        if (!cycle.isEmpty()) {
            message.append(" -> ").append(cycle.get(0));
        }
        String mod = cycle.isEmpty() ? "" : cycle.get(0);
        return ModDiagnostic.error("cycle", mod, message.toString(), cycle);
    }

    private static List<String> ids(List<ModManifest> mods) {
        ArrayList<String> ids = new ArrayList<>(mods.size());
        for (int i = 0; i < mods.size(); i++) {
            ids.add(mods.get(i).id());
        }
        return ids;
    }
}
