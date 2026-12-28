package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.item.ItemDefinition;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.ResourceOperationCoordinator;
import net.momirealms.craftengine.core.plugin.command.AbstractCommandFeature;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

public abstract class BukkitCommandFeature extends AbstractCommandFeature {

    public BukkitCommandFeature(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    protected final BukkitServerPlayer requirePlayer(CommandContext context) {
        return (BukkitServerPlayer) context.source().requirePlayer();
    }

    protected final Consumer<CommandContext> resourceChange(Consumer<CommandContext> operation) {
        return context -> {
            try (ResourceOperationCoordinator.Lease ignored = this.plugin().resourceOperations().acquire()) {
                operation.accept(context);
            } catch (ResourceOperationCoordinator.BusyException e) {
                this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_BUSY);
            }
        };
    }

    protected final void runForSender(CommandSourceStack source, Runnable task) {
        if (source instanceof BukkitCommandSourceStack bukkitSource) {
            bukkitSource.runForSender(task);
        } else {
            this.plugin().scheduler().platform().execute(task);
        }
    }

    @Nullable
    protected final ItemDefinition resolveItem(CommandContext context, TranslatableComponent missing) {
        if (this.plugin().isReloading()) {
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_BUSY);
            return null;
        }
        BukkitItemManager items = this.plugin().itemManager();
        String input = context.rawInput("id");
        Key id = KeyUtils.namespacedKeyToKey(context.get("id"));
        boolean shortName = input.indexOf(':') < 0;
        ItemDefinition definition = items.resolveCommandItem(id, shortName);
        if (definition == null) {
            List<String> candidates = shortName ? items.ambiguousItemIds(id.value()) : List.of();
            if (candidates.isEmpty()) {
                this.handleFailure(context, missing, Component.text(input));
            } else {
                this.handleFailure(context, MessageConstants.COMMAND_ITEM_AMBIGUOUS, Component.text(input), Component.text(String.join(", ", candidates)));
            }
        }
        return definition;
    }

    @Override
    public BukkitCraftEngine plugin() {
        return (BukkitCraftEngine) super.plugin();
    }
}
