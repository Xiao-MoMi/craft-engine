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
    private static final int BRUSHABLE_BLOCK_TYPE_ID = blockEntityTypeId("minecraft:brushable_block");
    private static final int SPAWNER_TYPE_ID = blockEntityTypeId("minecraft:mob_spawner");
    private static final int TRIAL_SPAWNER_TYPE_ID = VersionHelper.isOrAbove1_20_3 ? blockEntityTypeId("minecraft:trial_spawner") : -1;
    private static final int VAULT_TYPE_ID = VersionHelper.isOrAbove1_20_5 ? blockEntityTypeId("minecraft:vault") : -1;
    private static final String[] EQUIPMENT_SLOTS = {"mainhand", "offhand", "feet", "legs", "chest", "head", "body", "saddle"};

    private BlockEntityDataListener() {}

    private static int blockEntityTypeId(String key) {
        Object registry = BuiltInRegistriesProxy.BLOCK_ENTITY_TYPE;
        return RegistryProxy.INSTANCE.getId(registry, RegistryUtils.getRegistryValue(registry, KeyUtils.toIdentifier(key)));
    }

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
            return replaceItem(player, tag, "item");
        }
        if (typeId == VAULT_TYPE_ID) {
            CompoundTag shared = tag.getCompound("shared_data");
            return shared != null && replaceItem(player, shared, "display_item");
        }
        if (typeId == SPAWNER_TYPE_ID || typeId == TRIAL_SPAWNER_TYPE_ID) {
            CompoundTag spawnData = tag.getCompound(typeId == SPAWNER_TYPE_ID ? "SpawnData" : "spawn_data");
            CompoundTag entity = spawnData == null ? null : spawnData.getCompound("entity");
            return entity != null && processSpawnEntity(player, entity);
        }
        return replaceItemList(player, tag.getList("Items"), true);
    }

    private static boolean processSpawnEntity(BukkitServerPlayer player, CompoundTag entity) {
        boolean changed = false;
        if (VersionHelper.isOrAbove1_21_5) {
            CompoundTag equipment = entity.getCompound("equipment");
            if (equipment != null) {
                for (String slot : EQUIPMENT_SLOTS) {
                    changed |= replaceItem(player, equipment, slot);
                }
            }
        } else {
            changed |= replaceItemList(player, entity.getList("HandItems"), false);
            changed |= replaceItemList(player, entity.getList("ArmorItems"), false);
            changed |= replaceItem(player, entity, "SaddleItem");
            if (VersionHelper.isOrAbove1_20_5) {
                changed |= replaceItem(player, entity, "body_armor_item");
            } else {
                changed |= replaceItem(player, entity, "ArmorItem");
                changed |= replaceItem(player, entity, "DecorItem");
            }
        }

        // 手写的 Passengers NBT 会保留实体 ID 的原始写法，item 和 :item 都使用默认命名空间 minecraft
        String itemField = switch (entity.getString("id", "")) {
            case "minecraft:item", "item", ":item",
                 "minecraft:item_frame", "item_frame", ":item_frame",
                 "minecraft:glow_item_frame", "glow_item_frame", ":glow_item_frame",
                 "minecraft:eye_of_ender", "eye_of_ender", ":eye_of_ender",
                 "minecraft:fireball", "fireball", ":fireball",
                 "minecraft:small_fireball", "small_fireball", ":small_fireball",
                 "minecraft:snowball", "snowball", ":snowball",
                 "minecraft:egg", "egg", ":egg",
                 "minecraft:ender_pearl", "ender_pearl", ":ender_pearl",
                 "minecraft:experience_bottle", "experience_bottle", ":experience_bottle",
                 "minecraft:potion", "potion", ":potion",
                 "minecraft:splash_potion", "splash_potion", ":splash_potion",
                 "minecraft:lingering_potion", "lingering_potion", ":lingering_potion" -> "Item";
            case "minecraft:item_display", "item_display", ":item_display",
                 "minecraft:ominous_item_spawner", "ominous_item_spawner", ":ominous_item_spawner",
                 "minecraft:arrow", "arrow", ":arrow",
                 "minecraft:spectral_arrow", "spectral_arrow", ":spectral_arrow" -> "item";
            case "minecraft:firework_rocket", "firework_rocket", ":firework_rocket" -> "FireworksItem";
            case "minecraft:trident", "trident", ":trident" -> VersionHelper.isOrAbove1_20_3 ? "item" : "Trident";
            default -> null;
        };
        if (itemField != null) {
            changed |= replaceItem(player, entity, itemField);
        }
        if (entity.get("Passengers") instanceof ListTag passengers) {
            for (Tag passenger : passengers) {
                if (passenger instanceof CompoundTag passengerEntity) {
                    changed |= processSpawnEntity(player, passengerEntity);
                }
            }
        }
        return changed;
    }

    private static boolean replaceItem(BukkitServerPlayer player, CompoundTag parent, String key) {
        if (parent.get(key) instanceof CompoundTag itemTag) {
            CompoundTag converted = convertItem(player, itemTag);
            if (converted != null) {
                parent.put(key, converted);
                return true;
            }
        }
        return false;
    }

    private static boolean replaceItemList(BukkitServerPlayer player, @Nullable ListTag itemsTag, boolean slotted) {
        if (itemsTag == null) {
            return false;
        }
        boolean changed = false;
        for (int i = 0; i < itemsTag.size(); i++) {
            if (itemsTag.get(i) instanceof CompoundTag itemTag) {
                CompoundTag converted = convertItem(player, itemTag);
                if (converted != null) {
                    if (slotted) {
                        converted.putByte("Slot", itemTag.getByte("Slot"));
                    }
                    itemsTag.set(i, converted);
                    changed = true;
                }
            }
        }
        return changed;
    }

    @Nullable
    private static CompoundTag convertItem(BukkitServerPlayer player, CompoundTag itemTag) {
        if (itemTag.isEmpty()) {
            return null;
        }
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
