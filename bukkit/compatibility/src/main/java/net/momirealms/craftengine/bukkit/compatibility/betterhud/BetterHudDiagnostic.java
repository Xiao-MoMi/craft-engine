package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import net.momirealms.craftengine.core.plugin.logger.PluginLogger;

public final class BetterHudDiagnostic {
    private final String name;
    private long next;

    BetterHudDiagnostic(String name) {
        this.name = name;
    }

    synchronized void report(PluginLogger logger, Throwable failure) {
        long now = System.currentTimeMillis();
        if (now >= this.next) {
            this.next = now + 60_000;
            logger.warn("Skipped BetterHud " + this.name + " on Bedrock", failure);
        }
    }
}
