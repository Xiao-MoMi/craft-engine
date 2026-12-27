package net.momirealms.craftengine.core.plugin;

import java.util.Objects;
import java.util.concurrent.Executor;

public final class ReloadOptions {
    private final Executor asyncExecutor;
    private final Executor syncExecutor;
    private final boolean reloadRecipe;
    private final boolean callEvent;
    private final boolean reloadPack;
    private final boolean reloadHost;

    private ReloadOptions(Builder builder) {
        this.asyncExecutor = Objects.requireNonNull(builder.asyncExecutor, "asyncExecutor");
        this.syncExecutor = Objects.requireNonNull(builder.syncExecutor, "syncExecutor");
        this.reloadRecipe = builder.reloadRecipe;
        this.callEvent = builder.callEvent;
        this.reloadPack = builder.reloadPack;
        this.reloadHost = builder.reloadHost;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Executor asyncExecutor() {
        return this.asyncExecutor;
    }

    public Executor syncExecutor() {
        return this.syncExecutor;
    }

    public boolean reloadRecipe() {
        return this.reloadRecipe;
    }

    public boolean callEvent() {
        return this.callEvent;
    }

    public boolean reloadPack() {
        return this.reloadPack;
    }

    public boolean reloadHost() {
        return this.reloadHost;
    }

    public static final class Builder {
        private Executor asyncExecutor;
        private Executor syncExecutor;
        private boolean reloadRecipe;
        private boolean callEvent;
        private boolean reloadPack;
        private boolean reloadHost;

        private Builder() {
        }

        public Builder asyncExecutor(Executor asyncExecutor) {
            this.asyncExecutor = asyncExecutor;
            return this;
        }

        public Builder syncExecutor(Executor syncExecutor) {
            this.syncExecutor = syncExecutor;
            return this;
        }

        public Builder reloadRecipe(boolean reloadRecipe) {
            this.reloadRecipe = reloadRecipe;
            return this;
        }

        public Builder callEvent(boolean callEvent) {
            this.callEvent = callEvent;
            return this;
        }

        public Builder reloadPack(boolean reloadPack) {
            this.reloadPack = reloadPack;
            return this;
        }

        public Builder reloadHost(boolean reloadHost) {
            this.reloadHost = reloadHost;
            return this;
        }

        public ReloadOptions build() {
            return new ReloadOptions(this);
        }
    }
}
