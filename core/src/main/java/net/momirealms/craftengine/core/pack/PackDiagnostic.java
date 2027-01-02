package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.plugin.locale.TranslationManager;

import java.nio.file.Path;
import java.util.List;

public record PackDiagnostic(String id, Path path, boolean error, String key, List<String> arguments) {

    public PackDiagnostic {
        arguments = List.copyOf(arguments);
    }

    public static PackDiagnostic error(String id, Path path, String key, String... args) {
        return new PackDiagnostic(id, path, true, key, List.of(args));
    }

    public static PackDiagnostic warning(String id, Path path, String key, String... args) {
        return new PackDiagnostic(id, path, false, key, List.of(args));
    }

    public String message() {
        return TranslationManager.message(this.key, this.arguments.toArray(String[]::new));
    }
}
