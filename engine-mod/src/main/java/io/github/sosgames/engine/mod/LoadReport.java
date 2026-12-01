package io.github.sosgames.engine.mod;

import java.util.ArrayList;
import java.util.List;

/** Result of {@link LoadOrder#validate(List)} or {@link LoadOrder#sort(List)}. */
public final class LoadReport {
    private final boolean ok;
    private final List<ModDiagnostic> diagnostics;
    private final List<String> order;

    public LoadReport(List<ModDiagnostic> diagnostics, List<String> order) {
        this.diagnostics = List.copyOf(diagnostics == null ? List.of() : diagnostics);
        this.order = List.copyOf(order == null ? List.of() : order);
        boolean failed = false;
        for (int i = 0; i < this.diagnostics.size(); i++) {
            if (this.diagnostics.get(i).error()) {
                failed = true;
                break;
            }
        }
        this.ok = !failed;
    }

    public boolean ok() {
        return ok;
    }

    public List<ModDiagnostic> diagnostics() {
        return diagnostics;
    }

    public List<String> order() {
        return order;
    }

    public List<ModDiagnostic> errors() {
        return filter(true);
    }

    public List<ModDiagnostic> warnings() {
        return filter(false);
    }

    private List<ModDiagnostic> filter(boolean errors) {
        ArrayList<ModDiagnostic> list = new ArrayList<>();
        for (int i = 0; i < diagnostics.size(); i++) {
            ModDiagnostic diagnostic = diagnostics.get(i);
            if (diagnostic.error() == errors) {
                list.add(diagnostic);
            }
        }
        return List.copyOf(list);
    }
}
