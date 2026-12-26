package net.momirealms.craftengine.bedrock.geyser.entity;

import net.momirealms.craftengine.bedrock.geyser.entity.model.GeyserNativeModels;
import org.cloudburstmc.protocol.bedrock.data.entity.*;
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetEntityDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.SetEntityLinkPacket;
import org.geysermc.geyser.entity.EntityDataBehaviorRegistry;
import org.geysermc.geyser.entity.spawn.EntitySpawnContext;
import org.geysermc.geyser.entity.type.AreaEffectCloudEntity;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.EntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.FloatEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.level.particle.Particle;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;

public final class GeyserAreaEffectCloud extends AreaEffectCloudEntity {
    private final GeyserNativeModels.Connection models;
    private FloatEntityMetadata radius;
    private EntityMetadata<Particle, ?> particle;
    private EnumMap<EntityFlag, Boolean> carrierFlags;
    private boolean zeroRadiusCarrier;

    GeyserAreaEffectCloud(EntitySpawnContext context, @Nullable GeyserNativeModels.Connection models) {
        super(context);
        this.models = models;
    }

    @Override
    public void setRadius(FloatEntityMetadata radius) {
        // Geyser 会将半径限制在 0.5 以上，必须保留 Java 原值。
        this.radius = radius;
        super.setRadius(radius);
    }

    @Override
    public void setParticle(EntityMetadata<Particle, ?> particle) {
        this.particle = particle;
        super.setParticle(particle);
    }

    private boolean isInvisibleZeroRadius() {
        return this.radius != null
                && this.radius.getPrimitiveValue() == 0f
                && this.getFlag(EntityFlag.INVISIBLE)
                && this.bedrockDefinition == this.javaDefinition.defaultBedrockDefinition();
    }

    private boolean needsCarrier() {
        return this.zeroRadiusCarrier
                || (this.models != null
                && this.models.isAnchor(this.uuid)
                && this.bedrockDefinition == this.javaDefinition.defaultBedrockDefinition());
    }

    boolean isZeroRadiusCarrier() {
        return this.zeroRadiusCarrier;
    }

    @Override
    public float getBoundingBoxHeight() {
        // Geyser 按载体高度的 75% 计算座位，Java 的云使用完整高度。发给客户端的载体碰撞箱仍为零。
        float height = super.getBoundingBoxHeight();
        return this.zeroRadiusCarrier ? height / 0.75f : height;
    }

    @Override
    public void addAdditionalSpawnData(AddEntityPacket packet) {
        super.addAdditionalSpawnData(packet);
        this.zeroRadiusCarrier = this.isInvisibleZeroRadius();
        if (this.needsCarrier()) {
            packet.setIdentifier("minecraft:armor_stand");
            this.carrierFlags = new EnumMap<>(this.flags);
            this.applyCarrierData(packet.getMetadata(), true);
        } else {
            this.carrierFlags = null;
        }
    }

    @Override
    public void updateBedrockMetadata() {
        if (!this.valid) {
            return;
        }
        // 同一批元数据中的半径和隐身标志没有固定顺序。
        boolean previous = this.zeroRadiusCarrier;
        this.zeroRadiusCarrier = this.isInvisibleZeroRadius();
        if (this.needsCarrier() != (this.carrierFlags != null)) {
            this.respawn();
        } else if (this.carrierFlags == null) {
            super.updateBedrockMetadata();
        } else if (this.metadata.hasEntries() || !this.carrierFlags.equals(this.flags)) {
            SetEntityDataPacket packet = new SetEntityDataPacket();
            packet.setRuntimeEntityId(this.geyserId);
            this.metadata.apply(packet.getMetadata());
            this.applyCarrierData(packet.getMetadata(), false);
            if (!packet.getMetadata().isEmpty()) {
                this.session.sendUpstreamPacket(packet);
            }
        }
        if (previous != this.zeroRadiusCarrier && !this.passengers.isEmpty()) {
            this.updatePassengerOffsets();
        }
    }

    private void applyCarrierData(EntityDataMap data, boolean spawn) {
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_RADIUS);
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_PARTICLE);
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_DURATION);
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_SPAWN_TIME);
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_CHANGE_RATE);
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_CHANGE_ON_PICKUP);
        data.remove(EntityDataTypes.AREA_EFFECT_CLOUD_PICKUP_COUNT);
        data.remove(EntityDataTypes.EFFECT_COLOR);
        if (spawn || !this.carrierFlags.equals(this.flags)) {
            this.carrierFlags.putAll(this.flags);
            EnumMap<EntityFlag, Boolean> flags = new EnumMap<>(this.flags);
            flags.put(EntityFlag.INVISIBLE, true);
            flags.remove(EntityFlag.HAS_GRAVITY);
            flags.remove(EntityFlag.HAS_COLLISION);
            data.putFlags(flags);
        }
        if (spawn || data.containsKey(EntityDataTypes.WIDTH)) {
            data.put(EntityDataTypes.WIDTH, 0f);
        }
        if (spawn || data.containsKey(EntityDataTypes.HEIGHT)) {
            data.put(EntityDataTypes.HEIGHT, 0f);
        }
    }

    private void respawn() {
        // 只重建客户端实体，保留 Geyser 缓存中的骑乘关系和原始标志。
        RemoveEntityPacket remove = new RemoveEntityPacket();
        remove.setUniqueEntityId(this.geyserId);
        this.session.sendUpstreamPacket(remove);
        if (this.carrierFlags != null) {
            this.restoreCloud();
        }
        for (EntityDataType<?> type : EntityDataBehaviorRegistry.TRACKED_ENTITY_DATA) {
            this.replay(type);
        }
        this.spawnEntity();
        if (this.vehicle != null && this.visible(this.vehicle)) {
            this.link(this.vehicle, this, this.vehicle.getPassengers().indexOf(this));
        }
        for (int i = 0; i < this.passengers.size(); i++) {
            Entity passenger = this.passengers.get(i);
            if (this.visible(passenger)) {
                this.link(this, passenger, i);
            }
        }
    }

    private void restoreCloud() {
        // 发送后 Geyser 会清空脏元数据，重新生成默认云参数并应用最新的 Java 元数据。
        EntitySpawnContext context = new EntitySpawnContext(this.session, this.javaDefinition, this.entityId, this.geyserId);
        AreaEffectCloudEntity defaults = new AreaEffectCloudEntity(context);
        EntityDataMap data = new EntityDataMap();
        defaults.getMetadata().apply(data);
        for (EntityDataType<?> type : data.keySet()) {
            if (!EntityDataBehaviorRegistry.TRACKED_ENTITY_DATA.contains(type)) {
                this.copyDefault(data, type);
            }
        }
        if (this.radius != null) {
            super.setRadius(this.radius);
        }
        if (this.particle != null) {
            super.setParticle(this.particle);
        }
    }

    private <T> void copyDefault(EntityDataMap data, EntityDataType<T> type) {
        this.metadata.put(type, data.get(type));
    }

    private <T> void replay(EntityDataType<T> type) {
        T value = this.metadata.value(type);
        if (value != null) {
            this.metadata.put(type, value);
        }
    }

    private boolean visible(Entity entity) {
        return entity.isValid() && (this.models == null || !this.models.isHidden(entity.getEntityId()));
    }

    private void link(Entity vehicle, Entity passenger, int index) {
        EntityLinkData.Type type = index == 0 ? EntityLinkData.Type.RIDER : EntityLinkData.Type.PASSENGER;
        SetEntityLinkPacket packet = new SetEntityLinkPacket();
        packet.setEntityLink(new EntityLinkData(
                vehicle.geyserId(),
                passenger.geyserId(),
                type,
                true,
                false,
                0f
        ));
        this.session.sendUpstreamPacket(packet);
    }
}
