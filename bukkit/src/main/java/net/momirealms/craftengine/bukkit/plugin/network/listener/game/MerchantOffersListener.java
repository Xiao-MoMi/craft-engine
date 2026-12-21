package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import io.netty.buffer.ByteBuf;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.PacketUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.network.ItemPacketSource;
import net.momirealms.craftengine.core.item.trade.MerchantOffer;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.MutableBoolean;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.component.DataComponentExactPredicateProxy;
import net.momirealms.craftengine.proxy.minecraft.core.component.DataComponentMapProxy;
import net.momirealms.craftengine.proxy.minecraft.core.component.PatchedDataComponentMapProxy;
import net.momirealms.craftengine.proxy.minecraft.network.codec.StreamDecoderProxy;
import net.momirealms.craftengine.proxy.minecraft.network.codec.StreamEncoderProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.trading.ItemCostProxy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class MerchantOffersListener {
    public static final ByteBufferPacketListener INSTANCE = VersionHelper.isOrAbove1_20_5 ? new V1_20_5() : new V1_20();

    private MerchantOffersListener() {}

    private static class V1_20 implements ByteBufferPacketListener {
        private V1_20() {}

        @Override
        public void onPacketSend(NetWorkUser user, ByteBufPacketEvent event) {
            if (Config.disableItemOperations()) return;
            if (!(user instanceof BukkitServerPlayer serverPlayer)) return;
            FriendlyByteBuf buf = event.getBuffer();
            int containerId = buf.readContainerId();
            BukkitItemManager manager = BukkitItemManager.instance();
            List<MerchantOffer> merchantOffers = buf.readCollection(ArrayList::new, byteBuf -> {
                Item cost1 = PacketUtils.readItem(buf);
                Item result = PacketUtils.readItem(buf);
                Item cost2 = PacketUtils.readItem(buf);
                boolean outOfStock = byteBuf.readBoolean();
                int uses = byteBuf.readInt();
                int maxUses = byteBuf.readInt();
                int xp = byteBuf.readInt();
                int specialPrice = byteBuf.readInt();
                float priceMultiplier = byteBuf.readFloat();
                int demand = byteBuf.readInt();
                return new MerchantOffer(cost1, Optional.of(cost2), result, outOfStock, uses, maxUses, xp, specialPrice, priceMultiplier, demand);
            });

            MutableBoolean changed = new MutableBoolean(false);
            for (MerchantOffer offer : merchantOffers) {
                offer.applyClientboundData(item -> {
                    Optional<Item> remapped = manager.s2c(item, serverPlayer, ItemPacketSource.MERCHANT_OFFER);
                    if (remapped.isEmpty()) {
                        return item;
                    }
                    changed.set(true);
                    return remapped.get();
                });
            }

            if (changed.booleanValue()) {
                int villagerLevel = buf.readVarInt();
                int villagerXp = buf.readVarInt();
                boolean showProgress = buf.readBoolean();
                boolean canRestock = buf.readBoolean();

                event.setChanged(true);
                buf.clear();
                buf.writeVarInt(event.packetID());
                buf.writeContainerId(containerId);
                buf.writeCollection(merchantOffers, (byteBuf, offer) -> {
                    PacketUtils.writeItem(buf, offer.cost1());
                    PacketUtils.writeItem(buf, offer.result());
                    PacketUtils.writeItem(buf, offer.cost2().orElseThrow());
                    byteBuf.writeBoolean(offer.outOfStock());
                    byteBuf.writeInt(offer.uses());
                    byteBuf.writeInt(offer.maxUses());
                    byteBuf.writeInt(offer.xp());
                    byteBuf.writeInt(offer.specialPrice());
                    byteBuf.writeFloat(offer.priceMultiplier());
                    byteBuf.writeInt(offer.demand());
                });

                buf.writeVarInt(villagerLevel);
                buf.writeVarInt(villagerXp);
                buf.writeBoolean(showProgress);
                buf.writeBoolean(canRestock);
            }
        }
    }

    private static class V1_20_5 implements ByteBufferPacketListener {
        private V1_20_5() {
        }

        @SuppressWarnings("unchecked")
        @Override
        public void onPacketSend(NetWorkUser user, ByteBufPacketEvent event) {
            if (Config.disableItemOperations()) {
                return;
            }
            if (!(user instanceof BukkitServerPlayer serverPlayer)) {
                return;
            }
            FriendlyByteBuf buf = event.getBuffer();
            int containerId = buf.readContainerId();
            BukkitItemManager manager = BukkitItemManager.instance();
            ByteBuf friendlyBuf = PacketUtils.ensureNMSFriendlyByteBuf(buf.source());
            MutableBoolean changed = new MutableBoolean(false);
            List<Offer> merchantOffers = buf.readCollection(ArrayList::new, byteBuf -> {
                Object cost1 = StreamDecoderProxy.INSTANCE.decode(ItemCostProxy.STREAM_CODEC, friendlyBuf);
                Item result = PacketUtils.readItem(friendlyBuf);
                Optional<Object> cost2 = (Optional<Object>) StreamDecoderProxy.INSTANCE.decode(ItemCostProxy.OPTIONAL_STREAM_CODEC, friendlyBuf);
                boolean outOfStock = byteBuf.readBoolean();
                int uses = byteBuf.readInt();
                int maxUses = byteBuf.readInt();
                int xp = byteBuf.readInt();
                int specialPrice = byteBuf.readInt();
                float priceMultiplier = byteBuf.readFloat();
                int demand = byteBuf.readInt();

                cost1 = remapCost(cost1, manager, serverPlayer, changed);
                if (cost2.isPresent()) {
                    Object original = cost2.get();
                    Object remapped = remapCost(original, manager, serverPlayer, changed);
                    if (remapped != original) {
                        cost2 = Optional.of(remapped);
                    }
                }
                Optional<Item> remappedResult = manager.s2c(result, serverPlayer, ItemPacketSource.MERCHANT_OFFER);
                if (remappedResult.isPresent()) {
                    changed.set(true);
                    result = remappedResult.get();
                }
                return new Offer(cost1, result, cost2, outOfStock, uses, maxUses, xp, specialPrice, priceMultiplier, demand);
            });

            if (changed.booleanValue()) {
                int villagerLevel = buf.readVarInt();
                int villagerXp = buf.readVarInt();
                boolean showProgress = buf.readBoolean();
                boolean canRestock = buf.readBoolean();

                event.setChanged(true);
                buf.clear();
                buf.writeVarInt(event.packetID());
                buf.writeContainerId(containerId);
                buf.writeCollection(merchantOffers, (byteBuf, offer) -> {
                    StreamEncoderProxy.INSTANCE.encode(ItemCostProxy.STREAM_CODEC, friendlyBuf, offer.cost1());
                    PacketUtils.writeItem(friendlyBuf, offer.result());
                    StreamEncoderProxy.INSTANCE.encode(ItemCostProxy.OPTIONAL_STREAM_CODEC, friendlyBuf, offer.cost2());
                    byteBuf.writeBoolean(offer.outOfStock());
                    byteBuf.writeInt(offer.uses());
                    byteBuf.writeInt(offer.maxUses());
                    byteBuf.writeInt(offer.xp());
                    byteBuf.writeInt(offer.specialPrice());
                    byteBuf.writeFloat(offer.priceMultiplier());
                    byteBuf.writeInt(offer.demand());
                });

                buf.writeVarInt(villagerLevel);
                buf.writeVarInt(villagerXp);
                buf.writeBoolean(showProgress);
                buf.writeBoolean(canRestock);
            }
        }

        private static Object remapCost(Object cost, BukkitItemManager manager, BukkitServerPlayer player, MutableBoolean changed) {
            Item item = ItemStackUtils.wrap(ItemCostProxy.INSTANCE.getItemStack(cost));
            Optional<Item> remapped = manager.s2c(item, player, ItemPacketSource.MERCHANT_OFFER);
            if (remapped.isEmpty()) {
                return cost;
            }
            changed.set(true);
            Item clientItem = remapped.get();
            Object stack = clientItem.minecraftItem();
            Object predicate = ItemCostProxy.INSTANCE.getComponents(cost);
            Object empty = DataComponentMapProxy.INSTANCE.getEmpty();
            Object components = PatchedDataComponentMapProxy.INSTANCE.fromPatch(empty, ItemStackProxy.INSTANCE.getComponentsPatch(stack));
            if (!DataComponentExactPredicateProxy.INSTANCE.alwaysMatches(predicate)) {
                Object required = PatchedDataComponentMapProxy.INSTANCE.fromPatch(empty, DataComponentExactPredicateProxy.INSTANCE.asPatch(predicate));
                Set<Object> requiredTypes = DataComponentMapProxy.INSTANCE.keySet(required);
                Set<Object> patchedTypes = DataComponentMapProxy.INSTANCE.keySet(components);
                components = DataComponentMapProxy.INSTANCE.filter(ItemStackProxy.INSTANCE.getComponents(stack), type -> requiredTypes.contains(type) || patchedTypes.contains(type));
            }
            return ItemCostProxy.INSTANCE.newInstance(
                    ItemProxy.INSTANCE.getBuiltInRegistryHolder(ItemStackProxy.INSTANCE.getItem(stack)),
                    clientItem.count(),
                    DataComponentExactPredicateProxy.INSTANCE.allOf(components)
            );
        }

        private record Offer(Object cost1,
                             Item result,
                             Optional<Object> cost2,
                             boolean outOfStock,
                             int uses,
                             int maxUses,
                             int xp,
                             int specialPrice,
                             float priceMultiplier,
                             int demand) {
        }
    }
}
