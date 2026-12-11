package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.Nullable;

public final class BlockEntityDataListener implements ByteBufferPacketListener {
    public static final ByteBufferPacketListener INSTANCE = new BlockEntityDataListener();
    private static final int BRUSHABLE_BLOCK_TYPE_ID = RegistryProxy.INSTANCE.getId(BuiltInRegistriesProxy.BLOCK_ENTITY_TYPE, RegistryUtils.getRegistryValue(BuiltInRegistriesProxy.BLOCK_ENTITY_TYPE, KeyUtils.toIdentifier("minecraft:brushable_block")));

    private BlockEntityDataListener() {}

    @Override
    public void onPacketSend(NetWorkUser user, ByteBufPacketEvent event) {
        if (!Config.interceptItem()) {
            return;
        }
        FriendlyByteBuf buf = event.getBuffer();
        BlockPos pos = buf.readBlockPos();
        int entityType = buf.readVarInt();
        boolean named = !VersionHelper.isOrAbove1_20_2;
        CompoundTag tag = (CompoundTag) buf.readNbt(named);
        // todo 刷怪笼里的物品？
        boolean changed = processItemsTag((BukkitServerPlayer) user, entityType, tag);
        if (changed) {
            event.setChanged(true);
            buf.clear();
            buf.writeVarInt(event.packetID());
            buf.writeBlockPos(pos);
            buf.writeVarInt(entityType);
            buf.writeNbt(tag, named);
        }
    }

    static boolean processItemsTag(BukkitServerPlayer player, int typeId, @Nullable CompoundTag tag) {
        if (tag == null) {
            return false;
        }
        if (typeId == BRUSHABLE_BLOCK_TYPE_ID) {
            if (tag.get("item") instanceof CompoundTag itemTag) {
                CompoundTag converted = convertItem(player, itemTag);
                if (converted != null) {
                    tag.put("item", converted);
                    return true;
                }
            }
            return false;
        }
        if (!(tag.get("Items") instanceof ListTag itemsTag)) {
            return false;
        }
        boolean changed = false;
        for (int i = 0; i < itemsTag.size(); i++) {
            if (itemsTag.get(i) instanceof CompoundTag itemTag) {
                CompoundTag converted = convertItem(player, itemTag);
                if (converted != null) {
                    converted.putByte("Slot", itemTag.getByte("Slot"));
                    itemsTag.set(i, converted);
                    changed = true;
                }
            }
        }
        return changed;
    }

    @Nullable
    private static CompoundTag convertItem(BukkitServerPlayer player, CompoundTag itemTag) {
        Object stack = ItemStackUtils.parseMinecraftItem(itemTag);
        if (stack == null) {
            return null;
        }
        Item converted = BukkitItemManager.instance().s2c(ItemStackUtils.wrap(stack), player, ItemPacketSource.BLOCK_ENTITY).orElse(null);
        if (converted == null) {
            return null;
        }
        Tag result = ItemStackUtils.saveMinecraftItemStackAsTag(converted.minecraftItem());
        return result instanceof CompoundTag compound ? compound : null;
    }
}
