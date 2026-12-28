package net.momirealms.craftengine.core.plugin.command;

import java.util.ArrayList;
import java.util.List;

public class CommandConfig {
    private boolean enable = false;
    private boolean broadcastToAdmins;
    private List<String> usages = new ArrayList<>();
    private String permission = null;

    private CommandConfig() {
    }

    public CommandConfig(boolean enable, List<String> usages, String permission) {
        this.enable = enable;
        this.usages = usages;
        this.permission = permission;
    }

    public boolean isEnable() {
        return enable;
    }

    public boolean broadcastToAdmins() {
        return this.broadcastToAdmins;
    }

    public List<String> getUsages() {
        return usages;
    }

    public String getPermission() {
        return permission;
    }

    public static class Builder {
        private final CommandConfig config;

        public Builder() {
            this.config = new CommandConfig();
        }

        public Builder usages(List<String> usages) {
            config.usages = usages;
            return this;
        }

        public Builder permission(String permission) {
            config.permission = permission;
            return this;
        }

        public Builder enable(boolean enable) {
            config.enable = enable;
            return this;
        }

        public Builder broadcastToAdmins(boolean broadcastToAdmins) {
            this.config.broadcastToAdmins = broadcastToAdmins;
            return this;
        }

        public CommandConfig build() {
            return config;
        }
    }
}
