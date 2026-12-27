package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemDefinition;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.NamespacedKey;
import org.jetbrains.annotations.Nullable;

public final class DebugItemModelCommand extends BukkitCommandFeature {

    public DebugItemModelCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .optional("id", NamespacedKeyParser.INSTANCE, (context, input) -> plugin().itemManager().cachedCustomItemSuggestions())
                .handler(this::handleCommand);
    }

    @Override
    public String getFeatureID() {
        return "debug_item_model";
    }

    private void handleCommand(CommandContext context) {
        NamespacedKey namespacedKey = context.getOrDefault("id", null);
        CommandSourceStack source = context.source();
        Player player = source.player();

        if (namespacedKey != null) {
            Key itemId = KeyUtils.namespacedKeyToKey(namespacedKey);
            ItemDefinition itemDefinition = CraftEngineItems.byId(itemId);
            if (itemDefinition == null) {
                context.fail(DebugCommandOutput.error("Unknown custom item '" + itemId + "'"));
                return;
            }
            Item item = itemDefinition.buildItem(player);
            if (item == null || item.isEmpty()) {
                context.fail(DebugCommandOutput.error("Could not build custom item '" + itemId + "'"));
                return;
            }
            this.sendMessage(source, item, player);
            return;
        }

        if (player != null) {
            Item item = player.getItemInHand(InteractionHand.MAIN_HAND).copyWithCount(1);
            if (item.isEmpty()) {
                context.fail(DebugCommandOutput.error("The main hand is empty"));
                return;
            }
            this.sendMessage(source, item, player);
        } else {
            context.fail(DebugCommandOutput.error("An item ID is required from the console"));
        }
    }

    private void sendMessage(CommandSourceStack source, Item itemStack, @Nullable Player player) {
        Item clientBoundItem = plugin().itemManager().s2c(itemStack, player, ItemPacketSource.GENERIC).orElse(itemStack);
        String itemModel = clientBoundItem.itemModel().orElse("null");
        source.sendMessage(DebugCommandOutput.title("Item Model"));
        source.sendMessage(DebugCommandOutput.value("Model", itemModel));
    }

    @Override
    public boolean isAvailable() {
        return VersionHelper.isOrAbove1_21_2;
    }
}
