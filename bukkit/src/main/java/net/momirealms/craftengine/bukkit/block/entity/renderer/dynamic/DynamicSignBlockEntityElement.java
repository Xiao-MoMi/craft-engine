package net.momirealms.craftengine.bukkit.block.entity.renderer.dynamic;

import it.unimi.dsi.fastutil.ints.IntList;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.block.behavior.SignBlockBehavior;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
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

public final class DynamicSignBlockEntityElement implements BlockEntityElement {
    private final BlockPos pos;
    private final boolean front;
    private int entityId;
    private Object spawnPacket;
    private Object despawnPacket;
    private volatile @Nullable Object metadataPacket;

    public DynamicSignBlockEntityElement(BlockPos pos, boolean front) {
        this.pos = pos;
        this.front = front;
    }

    public boolean hasText() {
        return this.metadataPacket != null;
    }

    public void setText(SignBlockBehavior behavior, @Nullable Component text, float yaw) {
        if (text == null) {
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
                    EntityTypesProxy.TEXT_DISPLAY,
                    0,
                    Vec3Proxy.ZERO,
                    0
            );
            this.despawnPacket = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(IntList.of(this.entityId));
        }
        Vector3f center = this.front ? behavior.frontTextPosition : behavior.backTextPosition;
        TextTransform transform = TextTransform.of(center, behavior.textScale, this.front, yaw);
        Object component = ComponentUtils.adventureToMinecraft(text.colorIfAbsent(NamedTextColor.BLACK));
        List<Object> values = List.of(
                DisplayData.TextDisplayData.Text.createEntityData(component),
                DisplayData.TextDisplayData.BackgroundColor.createEntityData(0),
                DisplayData.TextDisplayData.LineWidth.createEntityData(Integer.MAX_VALUE),
                DisplayData.Scale.createEntityData(behavior.textScale),
                DisplayData.Translation.createEntityData(transform.translation()),
                DisplayData.LeftRotation.createEntityData(transform.rotation())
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

    record TextTransform(Vector3f translation, Quaternionf rotation) {
        static TextTransform of(Vector3f center, Vector3f scale, boolean front, float yaw) {
            // 前后共用朝南的局部坐标。背面文字额外转半圈，先将其中心逆转半圈以保持配置的位置。
            Quaternionf rotation = new Quaternionf().rotationY((float) Math.toRadians(front ? -yaw : 180f - yaw));
            Vector3f translation = new Vector3f(front ? center.x : -center.x, center.y, front ? center.z : -center.z);
            // 文本展示实体的首行起点为 (+1, 4×10−1) 像素，减去相对于四行中心的偏移。
            translation.sub(0.025f * scale.x, 19 * 0.025f * scale.y, 0);
            return new TextTransform(translation.rotate(rotation), rotation);
        }
    }
}
