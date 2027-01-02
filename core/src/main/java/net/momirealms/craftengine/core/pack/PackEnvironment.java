package net.momirealms.craftengine.core.pack;

import java.util.function.Function;

public record PackEnvironment(String minecraft, Function<String, String> pluginVersion) {
}
