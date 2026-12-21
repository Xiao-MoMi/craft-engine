package net.momirealms.craftengine.core.plugin.ui;

import net.momirealms.craftengine.core.entity.player.Player;

public interface UiWindow extends AutoCloseable {

    Player viewer();

    int containerId();

    boolean isActive();

    @Override
    void close();
}
