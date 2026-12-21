package net.momirealms.craftengine.bukkit.plugin.network.listener.game;

import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.plugin.network.event.ByteBufPacketEvent;
import net.momirealms.craftengine.core.plugin.network.listener.ByteBufferPacketListener;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.attributes.AttributeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.attributes.AttributesProxy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class UpdateAttributesListener implements ByteBufferPacketListener {
    public static final UpdateAttributesListener INSTANCE = new UpdateAttributesListener();
    private static final Object MAX_HEALTH_ATTRIBUTE = VersionHelper.isOrAbove1_20_5 ? HolderProxy.INSTANCE.value(AttributesProxy.MAX_HEALTH) : null;
    public static final int BLOCK_BREAK_SPEED = VersionHelper.isOrAbove1_20_5 ? RegistryProxy.INSTANCE.getId(BuiltInRegistriesProxy.ATTRIBUTE, HolderProxy.INSTANCE.value(AttributesProxy.BLOCK_BREAK_SPEED)) : -1;
    public static final int MAX_HEALTH = VersionHelper.isOrAbove1_20_5 ? RegistryProxy.INSTANCE.getId(BuiltInRegistriesProxy.ATTRIBUTE, MAX_HEALTH_ATTRIBUTE) : -1;
    public static final UUID CUSTOM_HARDNESS_UUID = UUID.nameUUIDFromBytes(Key.ce("custom_hardness").asString().getBytes(StandardCharsets.UTF_8));

    @Override
    public void onPacketSend(NetWorkUser user, ByteBufPacketEvent event) {
        if (!VersionHelper.isOrAbove1_20_5) {
            return;
        }
        boolean changed = false;
        Player player = (Player) user;
        if (player.clientSideCanBreak() && !Config.enableHealthScaling()) {
            return;
        }
        BukkitServerPlayer serverPlayer = (BukkitServerPlayer) user;

        FriendlyByteBuf buf = event.getBuffer();
        int entityId = buf.readVarInt();
        if (entityId != player.entityId()) {
            return;
        }

        List<AttributeSnapshot> attributeSnapshots = new ArrayList<>();
        int snapshotCount = buf.readVarInt();
        for (int i = 0; i < snapshotCount; i++) {
            int attributeId = buf.readVarInt();
            double baseValue = buf.readDouble();

            int modifierCount = buf.readVarInt();
            List<AttributeModifier> modifiers;
            if (attributeId == BLOCK_BREAK_SPEED && !player.clientSideCanBreak()) {
                // Consume the replaced modifiers before reading the next attribute in this packet
                for (int j = 0; j < modifierCount; j++) {
                    int idBytes = VersionHelper.isOrAbove1_21 ? buf.readVarInt() : 2 * Long.BYTES;
                    buf.skipBytes(idBytes + Double.BYTES + Byte.BYTES);
                }
                modifiers = List.of(VersionHelper.isOrAbove1_21 ?
                        new AttributeModifier1_21(Key.ce("custom_hardness"), -999d, (byte) 0) :
                        new AttributeModifier1_20_5(CUSTOM_HARDNESS_UUID, -999d, (byte) 0)
                );
                baseValue = 0;
                changed = true;
            } else {
                modifiers = new ArrayList<>(modifierCount);
                if (VersionHelper.isOrAbove1_21) {
                    for (int j = 0; j < modifierCount; j++) {
                        Key modifierName = buf.readKey();
                        double modifierValue = buf.readDouble();
                        byte operation = buf.readByte();
                        modifiers.add(new AttributeModifier1_21(modifierName, modifierValue, operation));
                    }
                } else {
                    for (int j = 0; j < modifierCount; j++) {
                        UUID uuid = buf.readUUID();
                        double modifierValue = buf.readDouble();
                        byte operation = buf.readByte();
                        modifiers.add(new AttributeModifier1_20_5(uuid, modifierValue, operation));
                    }
                }
                if (attributeId == MAX_HEALTH && Config.enableHealthScaling()) {
                    // 按原版运算规则从包内 base+修饰符算出客户端可见的血量上限
                    double finalMaxHealth = AttributeProxy.INSTANCE.sanitizeValue(MAX_HEALTH_ATTRIBUTE, computeFinalValue(baseValue, modifiers));
                    serverPlayer.setClientSideMaxHealth(finalMaxHealth);
                    if (finalMaxHealth > Config.healthScalingThreshold()) {
                        // 血条上限固定为视觉上限，修饰符清空避免客户端自行算出真实值
                        baseValue = Config.healthScalingVisualMaxHealth();
                        modifiers = List.of();
                        changed = true;
                    }
                }
            }
            attributeSnapshots.add(new AttributeSnapshot(attributeId, baseValue, modifiers));
        }

        if (changed) {
            event.setChanged(true);
            buf.clear();
            buf.writeVarInt(event.packetID());
            buf.writeVarInt(entityId);
            buf.writeVarInt(attributeSnapshots.size());
            for (AttributeSnapshot attributeSnapshot : attributeSnapshots) {
                buf.writeVarInt(attributeSnapshot.attributeType);
                buf.writeDouble(attributeSnapshot.base);
                buf.writeVarInt(attributeSnapshot.modifiers.size());
                for (AttributeModifier modifier : attributeSnapshot.modifiers) {
                    if (modifier instanceof AttributeModifier1_21(Key modifierName, double value, byte operation1)) {
                        buf.writeKey(modifierName);
                        buf.writeDouble(value);
                        buf.writeByte(operation1);
                    } else if (modifier instanceof AttributeModifier1_20_5(UUID uuid, double modifierValue, byte operation)) {
                        buf.writeUUID(uuid);
                        buf.writeDouble(modifierValue);
                        buf.writeByte(operation);
                    }
                }
            }
        }
    }

    public record AttributeSnapshot(int attributeType, double base, List<AttributeModifier> modifiers) {
    }

    private static double computeFinalValue(double base, List<AttributeModifier> modifiers) {
        double value = base;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.operation() == 0) {
                value += modifier.modifierValue();
            }
        }
        double phaseBase = value;
        for (AttributeModifier modifier : modifiers) {
            if (modifier.operation() == 1) {
                value += phaseBase * modifier.modifierValue();
            }
        }
        for (AttributeModifier modifier : modifiers) {
            if (modifier.operation() == 2) {
                value *= 1 + modifier.modifierValue();
            }
        }
        return value;
    }

    interface AttributeModifier {

        double modifierValue();

        byte operation();
    }

    record AttributeModifier1_21(Key modifierName, double modifierValue, byte operation) implements AttributeModifier {
    }

    record AttributeModifier1_20_5(UUID uuid, double modifierValue, byte operation) implements AttributeModifier {
    }
}
