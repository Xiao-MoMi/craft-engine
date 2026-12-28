package net.momirealms.craftengine.bukkit.block.entity.renderer.dynamic;

import it.unimi.dsi.fastutil.ints.IntList;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.display.ItemDisplayContext;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

public final class DynamicShelfBlockEntityElement implements BlockEntityElement {
    private static final float SLOT_SPACING = 5f / 16f;
    private static final float DEPTH = (4f - 0.04f) / 16f;
    private static final Object SCALE = DisplayData.Scale.createEntityData(new Vector3f(0.25f));
    private static final Object ON_SHELF = DisplayData.ItemDisplayData.ItemTransform.createEntityData(ItemDisplayContext.ON_SHELF.id());
    private final BlockPos pos;
    private final int slot;
    private int entityId;
    private Object spawnPacket;
    private Object despawnPacket;
    private volatile @Nullable Object metadataPacket;

    public DynamicShelfBlockEntityElement(BlockPos pos, int slot) {
        this.pos = pos;
        this.slot = slot;
    }

    public boolean hasItem() {
        return this.metadataPacket != null;
    }

    public void setItem(Direction facing, Item item) {
        if (item.isEmpty()) {
            this.metadataPacket = null;
            return;
        }
        if (this.spawnPacket == null) {
            this.entityId = EntityUtils.ENTITY_COUNTER.incrementAndGet();
            this.spawnPacket = ClientboundAddEntityPacketProxy.INSTANCE.newInstance(
                    this.entityId,
                    UUID.randomUUID(),
                    this.pos.x + 0.5,
                    this.pos.y + 0.5,
                    this.pos.z + 0.5,
                    0,
                    0,
                    EntityTypesProxy.ITEM_DISPLAY,
                    0,
                    Vec3Proxy.ZERO,
                    0
            );
            this.despawnPacket = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(IntList.of(this.entityId));
        }
        // 物品展示实体会额外绕 Y 轴旋转半圈，使用反向朝向并将局部槽位一同反转。
        Quaternionf rotation = new Quaternionf().rotationY((float) Math.toRadians(-Direction.getYaw(facing.opposite())));
        Vector3f translation = new Vector3f((1 - this.slot) * SLOT_SPACING, 0f, DEPTH).rotate(rotation);
        List<Object> values = List.of(
                DisplayData.ItemDisplayData.ItemStack.createEntityData(item.minecraftItem()),
                ON_SHELF,
                SCALE,
                DisplayData.Translation.createEntityData(translation),
                DisplayData.LeftRotation.createEntityData(rotation)
        );
        this.metadataPacket = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(this.entityId, values);
    }

    @Override
    public void show(@NotNull Player player) {
        Object metadata = this.metadataPacket;
        if (metadata == null) {
            return;
        }
        float range = (float) player.displayEntityViewDistance();
        if (range == 1f) {
            player.sendPackets(List.of(this.spawnPacket, metadata), false);
        } else {
            Object viewRange = ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(this.entityId, List.of(DisplayData.ViewRange.createEntityData(range)));
            player.sendPackets(List.of(this.spawnPacket, metadata, viewRange), false);
        }
    }

    @Override
    public void hide(@NotNull Player player) {
        if (this.despawnPacket != null) {
            player.sendPacket(this.despawnPacket, false);
        }
    }

    @Override
    public void update(@NotNull Player player) {
        Object metadata = this.metadataPacket;
        if (metadata != null) {
            player.sendPacket(metadata, false);
        }
    }
}
