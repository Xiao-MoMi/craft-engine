package net.momirealms.craftengine.bukkit.plugin.network.listener.common;

import net.kyori.adventure.text.event.HoverEvent;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.context.NetworkTextReplaceContext;
import net.momirealms.craftengine.core.plugin.network.ConnectionState;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.plugin.network.protocol.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.network.protocol.dialog.DialogPacketInspection;
import net.momirealms.craftengine.core.plugin.network.protocol.dialog.DialogTypes;
import net.momirealms.craftengine.core.plugin.text.component.ComponentProvider;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.MutableBoolean;
import net.momirealms.sparrow.nbt.CompoundTag;

import java.util.Map;
import java.util.Optional;

public final class ShowDialogListener implements ByteBufferPacketListener {
    public static final ShowDialogListener INSTANCE = new ShowDialogListener();

    @Override
    public void onPacketSend(NetWorkUser user, ByteBufPacketEvent event) {
        if (!Config.interceptDialog()) {
            return;
        }
        FriendlyByteBuf buf = event.getBuffer();
        boolean hasHolder = user.encoderState() == ConnectionState.PLAY;
        if (hasHolder && buf.readVarInt() != 0) {
            return;
        }
        BukkitNetworkManager networkManager = BukkitNetworkManager.instance();
        if (!(buf.readNbt(false) instanceof CompoundTag tag) || !DialogPacketInspection.requiresProcessing(tag, networkManager::hasNetworkTag)) {
            return;
        }
        Player player = (Player) user;
        Dialog dialog = DialogTypes.read(tag);
        MutableBoolean changed = new MutableBoolean(false);
        dialog.applyClientboundData(item -> {
            Optional<Item> remapped = BukkitItemManager.instance().s2c(item, player, ItemPacketSource.DIALOG);
            if (remapped.isEmpty()) {
                return item;
            }
            changed.set(true);
            return remapped.get();
        });
        dialog.replaceNetworkTags(component -> {
            Map<String, ComponentProvider> tokens = networkManager.matchNetworkTags(AdventureHelper.componentToNbt(component));
            if (!tokens.isEmpty()) {
                changed.set(true);
                component = AdventureHelper.replaceText(component, tokens, NetworkTextReplaceContext.of(player));
            }
            if (Config.disableItemOperations()) {
                return component;
            }
            // hover show_item 里的物品和物品正文一样要重映射
            return AdventureHelper.replaceShowItem(component, showItem -> {
                HoverEvent.ShowItem remapped = ComponentUtils.replaceShowItem(showItem, (BukkitServerPlayer) user, ItemPacketSource.DIALOG);
                if (remapped != showItem) {
                    changed.set(true);
                }
                return remapped;
            });
        });
        if (changed.booleanValue()) {
            CompoundTag updated = dialog.save();
            event.setChanged(true);
            buf.clear();
            buf.writeVarInt(event.packetID());
            if (hasHolder) {
                buf.writeVarInt(0);
            }
            buf.writeNbt(updated, false);
        }
    }
}
