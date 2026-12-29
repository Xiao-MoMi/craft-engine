package net.momirealms.craftengine.bukkit.entity.furniture.element;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.bukkit.util.PacketUtils;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.data.FurnitureDataResolver;
import net.momirealms.craftengine.core.entity.furniture.data.ItemPatch;
import net.momirealms.craftengine.core.entity.furniture.element.TransformableFurnitureElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;

public final class ItemFurnitureElement extends AbstractConditionalFurnitureElement implements TransformableFurnitureElement {
    public final ItemFurnitureElementConfig config;
    public final Furniture furniture;
    public final FurnitureDataResolver<ItemPatch> itemPatch;
    public final WorldPosition position;
    public final int entityId1;
    public final int entityId2;
    public final Object despawnPacket;
    public final Object cachedSpawnPacket1;
    public final Object cachedSpawnPacket2;
    public final Object cachedRidePacket;

    ItemFurnitureElement(Furniture furniture, ItemFurnitureElementConfig config, WorldPosition pos) {
        this(furniture, config, pos, EntityUtils.ENTITY_COUNTER.incrementAndGet(), EntityUtils.ENTITY_COUNTER.incrementAndGet());
    }

    ItemFurnitureElement(Furniture furniture, ItemFurnitureElementConfig config, WorldPosition pos, int entityId1, int entityId2) {
        super(config.predicate);
        this.furniture = furniture;
        this.itemPatch = config.createItemPatch(furniture);
        this.config = config;
        this.entityId1 = entityId1;
        this.entityId2 = entityId2;
        this.position = pos;
        this.cachedSpawnPacket1 = ClientboundAddEntityPacketProxy.INSTANCE.newInstance(
                entityId1, UUID.randomUUID(), position.x, position.y, position.z,
                0, 0, EntityTypesProxy.ITEM_DISPLAY, 0, Vec3Proxy.ZERO, 0
        );
        this.cachedSpawnPacket2 = ClientboundAddEntityPacketProxy.INSTANCE.newInstance(
                entityId2, UUID.randomUUID(), position.x, position.y, position.z,
                0, 0, EntityTypesProxy.ITEM, 0, Vec3Proxy.ZERO, 0
        );
        this.cachedRidePacket = PacketUtils.createClientboundSetPassengersPacket(entityId1, entityId2);
        this.despawnPacket = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(MiscUtils.init(new IntArrayList(),
                a -> {
                    a.add(entityId1);
                    a.add(entityId2);
                }
        ));
    }

    @Override
    public @NotNull Furniture furniture() {
        return this.furniture;
    }

    @Override
    public void showInternal(Player player) {
        Object metadata = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(this.entityId2, this.config.metadata.apply(player, this.itemPatch));
        player.sendBundlePacket(List.of(this.cachedSpawnPacket1, this.cachedSpawnPacket2, this.cachedRidePacket, metadata));
    }

    @Override
    public void hide(Player player) {
        player.sendPacket(this.despawnPacket);
    }

    @Override
    public void update(Player player) {
        player.sendPacket(ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(this.entityId2, this.config.metadata.apply(player, this.itemPatch)));
    }

    @Override
    public void gatherInteractableEntityId(IntConsumer collector) {
    }


    @Override
    public int entityId() {
        return this.entityId1;
    }

    @Override
    public void update(Player player, TransformableFurnitureElement previous) {
        // 按玩家实际已显示的位置比较，允许跳过中间变体快照。
        if (!this.position.equals(previous.position())) {
            player.sendPacket(EntityUtils.createUpdatePosPacket(
                    this.entityId1,
                    this.position.x,
                    this.position.y,
                    this.position.z,
                    0,
                    0,
                    false
            ));
        }
        this.update(player);
    }

    @Override
    public @NotNull WorldPosition position() {
        return this.position;
    }
}
