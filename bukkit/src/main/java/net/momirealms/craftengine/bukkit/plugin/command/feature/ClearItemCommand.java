package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.command.TargetCommand;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.util.InventoryUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.FlagKeys;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.UniqueKey;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.AbstractContainerMenuProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.InventoryMenuProxy;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public final class ClearItemCommand extends TargetCommand {

    public ClearItemCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .flag(FlagKeys.SILENT_FLAG)
                .flag(FlagKeys.MATCH_TAG_FLAG)
                .required("player", SelectorParser.PLAYERS)
                .required("id", NamespacedKeyParser.INSTANCE, (context, input) -> this.plugin().itemManager().cachedClearItemSuggestions())
                .optional("amount", NumberParser.integerParser(0))
                .handler(context -> {
                    if (this.plugin().isReloading()) {
                        this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_BUSY);
                        return;
                    }
                    Collection<Player> players = context.get("player");
                    int amount = context.getOrDefault("amount", -1);
                    NamespacedKey namespacedKey = context.get("id");
                    Key idOrTag = KeyUtils.namespacedKeyToKey(namespacedKey);
                    BukkitItemManager items = this.plugin().itemManager();
                    Predicate<Key> matches;
                    if (context.flags().hasFlag(FlagKeys.MATCH_TAG)) {
                        Set<Key> ids = new HashSet<>();
                        for (UniqueKey key : items.itemIdsByTag(idOrTag)) {
                            ids.add(key.key());
                        }
                        matches = ids::contains;
                    } else {
                        matches = idOrTag::equals;
                    }
                    Predicate<Object> predicate = stack -> matches.test(items.wrap(ItemStackUtils.getBukkitStack(stack)).id());
                    boolean single = players.size() == 1;
                    Component target = single ? Component.text(players.iterator().next().getName()) : Component.text(players.size());
                    Outcome noMatch = Outcome.failure((single ? MessageConstants.COMMAND_ITEM_CLEAR_FAILED_SINGLE : MessageConstants.COMMAND_ITEM_CLEAR_FAILED_MULTIPLE).arguments(target));
                    this.applyToEntities(context, players, player -> {
                        Object serverPlayer = CraftEntityProxy.INSTANCE.getEntity(player);
                        Object inventory = PlayerProxy.INSTANCE.getInventory(serverPlayer);
                        Object inventoryMenu = PlayerProxy.INSTANCE.getInventoryMenu(serverPlayer);
                        int count = InventoryUtils.clearOrCountMatchingItems(inventory, predicate, amount, InventoryMenuProxy.INSTANCE.getCraftSlots(inventoryMenu));
                        if (count == 0) {
                            return CompletableFuture.completedFuture(noMatch);
                        }
                        if (amount != 0) {
                            AbstractContainerMenuProxy.INSTANCE.broadcastChanges(PlayerProxy.INSTANCE.getContainerMenu(serverPlayer));
                            InventoryMenuProxy.INSTANCE.slotsChanged(inventoryMenu, inventory);
                        }
                        return CompletableFuture.completedFuture(Outcome.counted(count));
                    }, (size, total) -> {
                        TranslatableComponent message = amount == 0
                                ? (single ? MessageConstants.COMMAND_ITEM_CLEAR_TEST_SINGLE : MessageConstants.COMMAND_ITEM_CLEAR_TEST_MULTIPLE)
                                : (single ? MessageConstants.COMMAND_ITEM_CLEAR_SUCCESS_SINGLE : MessageConstants.COMMAND_ITEM_CLEAR_SUCCESS_MULTIPLE);
                        TranslatableComponent result = message.arguments(Component.text(total), single ? target : Component.text(size));
                        return amount == 0 ? Outcome.success(result) : Outcome.changed(result);
                    });
                });
    }

    @Override
    public String getFeatureID() {
        return "clear_item";
    }
}
