package net.momirealms.craftengine.core.plugin.dialog.action;

import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.dialog.DialogResponse;

@FunctionalInterface
public interface DialogCallback {

    void accept(DialogResponse response, Player player);
}
