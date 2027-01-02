package net.momirealms.craftengine.core.pack;

import java.util.*;

public record PackCheckResult(int total, int passed, int warnings, int errors, List<PackDiagnostic> diagnostics) {

    public PackCheckResult {
        diagnostics = List.copyOf(diagnostics);
    }

    static PackCheckResult summarize(PackRegistry registry, List<PackDiagnostic> diagnostics) {
        // Conflicting sources share an ID. Count each rejected path separately from the selected pack.
        Map<PackDiagnostic, PackEntry> rejected = new IdentityHashMap<>();
        for (PackEntry entry : registry.entries()) {
            if (entry.pack() == null) {
                rejected.put(entry.reason(), entry);
            }
        }
        Set<PackEntry> errors = new HashSet<>();
        Set<PackEntry> warnings = new HashSet<>();
        for (PackDiagnostic issue : diagnostics) {
            PackEntry entry = rejected.getOrDefault(issue, registry.entry(issue.id()));
            if (entry != null) {
                (issue.error() ? errors : warnings).add(entry);
            }
        }
        warnings.removeAll(errors);
        int total = registry.entries().size();
        return new PackCheckResult(total, total - warnings.size() - errors.size(), warnings.size(), errors.size(), diagnostics);
    }
}
