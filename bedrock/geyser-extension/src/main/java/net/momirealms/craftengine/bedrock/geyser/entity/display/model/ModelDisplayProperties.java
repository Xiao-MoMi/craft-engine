package net.momirealms.craftengine.bedrock.geyser.entity.display.model;

import net.momirealms.craftengine.bedrock.BedrockDisplayStyle;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.geyser.entity.GeyserPropertyRegistration;
import net.momirealms.craftengine.bedrock.geyser.entity.display.DisplayPose;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.Appearance;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserDyeProperties;
import org.cloudburstmc.math.imaginary.Quaternionf;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.cloudburstmc.protocol.bedrock.data.entity.FloatEntityProperty;
import org.cloudburstmc.protocol.bedrock.data.entity.IntEntityProperty;
import org.cloudburstmc.protocol.bedrock.packet.AddEntityPacket;
import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;
import org.geysermc.geyser.api.entity.property.BatchPropertyUpdater;
import org.geysermc.geyser.api.entity.property.type.GeyserFloatEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.util.Identifier;
import org.jetbrains.annotations.Nullable;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.DISPLAY_DYE;

public final class ModelDisplayProperties {
    private static final String DISPLAY = BedrockPackLayout.ID_PREFIX + "item_display";
    private static final String PARTITION = DISPLAY + "_";
    private static final int SHAPE_INDEX = 0;
    private static final int INTERPOLATION_INDEX = 17;
    private static final int STYLE_INDEX = 31;
    private static final int INTEGER_FIELDS = (1 << SHAPE_INDEX) | (1 << 1) | (1 << 2) | (1 << INTERPOLATION_INDEX) | (1 << STYLE_INDEX);
    private final Identifier id;
    private GeyserIntEntityProperty style;
    private GeyserIntEntityProperty shape;
    private GeyserDyeProperties dye;
    private Axes translation;
    private Rotation left;
    private Axes scale;
    private Rotation right;
    private GeyserIntEntityProperty interpolation;
    private GeyserFloatEntityProperty duration;
    private GeyserFloatEntityProperty delay;
    private Axes modelPosition;
    private Axes modelRotation;
    private Axes modelScale;
    private GeyserFloatEntityProperty pitch;
    private GeyserFloatEntityProperty yaw;

    ModelDisplayProperties(Identifier id) {
        this.id = id;
    }

    Identifier id() {
        return this.id;
    }

    public static boolean replacesEmptyDisplay(AddEntityPacket first, RemoveEntityPacket remove, AddEntityPacket target) {
        long id = first.getRuntimeEntityId();
        if (!DISPLAY.equals(first.getIdentifier()) || id <= 0 || id != first.getUniqueEntityId() || id != remove.getUniqueEntityId()
                || id != target.getRuntimeEntityId() || id != target.getUniqueEntityId()) {
            return false;
        }
        String name = target.getIdentifier();
        if (name == null || !name.startsWith(PARTITION) || name.length() == PARTITION.length() || name.charAt(PARTITION.length()) == '0') {
            return false;
        }
        for (int i = PARTITION.length(); i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        // 只合并初始空片和紧随的完整快照。后续换模、头颅、手持和骑乘保留各自的生命周期。
        return standalone(first) && standalone(target)
                && integer(first, SHAPE_INDEX) == 0 && integer(target, SHAPE_INDEX) > 0
                && ModelDisplayInterpolation.initialReplacement(integer(first, INTERPOLATION_INDEX), integer(target, INTERPOLATION_INDEX));
    }

    private static boolean standalone(AddEntityPacket packet) {
        if (!packet.getEntityLinks().isEmpty() || packet.getMetadata().getFlag(EntityFlag.RIDING)
                || packet.getMetadata().containsKey(EntityDataTypes.SEAT_OFFSET)
                || packet.getProperties().getIntProperties().size() != 5 || packet.getProperties().getFloatProperties().size() != 27) {
            return false;
        }
        // 仅识别此处注册的完整 32 项布局。索引缺失、重复或类型变化时保持原样。
        int fields = 0;
        for (IntEntityProperty property : packet.getProperties().getIntProperties()) {
            int index = property.getIndex();
            if (index < 0 || index >= Integer.SIZE || (index == STYLE_INDEX && (property.getValue() & BedrockDisplayStyle.HIDDEN_FLAG) != 0)) {
                return false;
            }
            fields |= 1 << index;
        }
        if (fields != INTEGER_FIELDS) {
            return false;
        }
        for (FloatEntityProperty property : packet.getProperties().getFloatProperties()) {
            int index = property.getIndex();
            if (index < 0 || index >= Integer.SIZE) {
                return false;
            }
            fields |= 1 << index;
        }
        return fields == -1;
    }

    private static int integer(AddEntityPacket packet, int index) {
        for (IntEntityProperty property : packet.getProperties().getIntProperties()) {
            if (property.getIndex() == index) {
                return property.getValue();
            }
        }
        return -1;
    }

    void register(GeyserDefineEntityPropertiesEvent event) {
        GeyserPropertyRegistration properties = new GeyserPropertyRegistration(event, this.id);
        this.shape = properties.registerInteger("ce:shape", 0, 1000000, 0);
        this.dye = GeyserDyeProperties.register(properties, DISPLAY_DYE);
        this.translation = axes(properties, "pos", 0);
        this.left = new Rotation(axes(properties, "left", 0), property(properties, "left_w", 1));
        this.scale = axes(properties, "size", 1);
        this.right = new Rotation(axes(properties, "right", 0), property(properties, "right_w", 1));
        this.interpolation = properties.registerInteger("ce:interpolation", 0, 1000000, 0);
        this.duration = property(properties, "duration", 0);
        this.delay = property(properties, "delay", 0);
        this.modelPosition = axes(properties, "model_pos", 0);
        this.modelRotation = axes(properties, "model_rot", 0);
        this.modelScale = axes(properties, "model_size", 1);
        this.pitch = property(properties, "pitch", 0);
        this.yaw = property(properties, "yaw", 0);
        // 第 32 个属性的低三位表示朝向和可见性，高位按载体存手持类型或皮肤序号。
        this.style = properties.registerInteger(BedrockDisplayStyle.PROPERTY, 0, BedrockDisplayStyle.MAX, 0);
    }

    private static Axes axes(GeyserPropertyRegistration properties, String name, float initial) {
        return new Axes(property(properties, name + "_x", initial), property(properties, name + "_y", initial), property(properties, name + "_z", initial));
    }

    void style(BatchPropertyUpdater batch, int value) {
        batch.update(this.style, value);
    }

    void orientation(BatchPropertyUpdater batch, float yaw, float pitch, boolean yawChanged, boolean pitchChanged) {
        if (yawChanged) {
            batch.update(this.yaw, yaw);
        }
        if (pitchChanged) {
            batch.update(this.pitch, pitch);
        }
    }

    void dye(BatchPropertyUpdater batch, int color) {
        this.dye.write(batch, color);
    }

    void model(BatchPropertyUpdater batch, int shape, Appearance model, int previousShape, @Nullable Appearance previous) {
        if (previous == null || shape != previousShape) {
            batch.update(this.shape, shape);
        }
        this.modelPosition.write(batch, model.translation(), previous == null ? null : previous.translation());
        this.modelRotation.write(batch, model.rotation(), previous == null ? null : previous.rotation());
        this.modelScale.write(batch, model.scale(), previous == null ? null : previous.scale());
    }

    private static GeyserFloatEntityProperty property(GeyserPropertyRegistration properties, String name, float initial) {
        return properties.registerFloat("ce:" + name, -1000000f, 1000000f, initial);
    }

    void interpolation(BatchPropertyUpdater batch, int sequence, ModelDisplayInterpolation state, boolean durationChanged, boolean delayChanged) {
        batch.update(this.interpolation, sequence);
        if (durationChanged) {
            batch.update(this.duration, state.duration());
        }
        if (delayChanged) {
            batch.update(this.delay, state.delay());
        }
    }

    void pose(BatchPropertyUpdater batch, DisplayPose pose, @Nullable DisplayPose previous) {
        Vector3f position = pose.translation();
        if (previous == null || Float.compare(position.getX(), previous.translation().getX()) != 0) {
            batch.update(this.translation.x(), position.getX() * 16);
        }
        if (previous == null || Float.compare(position.getY(), previous.translation().getY()) != 0) {
            batch.update(this.translation.y(), position.getY() * 16);
        }
        if (previous == null || Float.compare(position.getZ(), previous.translation().getZ()) != 0) {
            batch.update(this.translation.z(), -position.getZ() * 16);
        }
        boolean leftChanged = previous == null || !pose.left().equals(previous.left());
        boolean rightChanged = previous == null || !pose.right().equals(previous.right());
        if (leftChanged) {
            this.left.write(batch, pose.left());
        }
        if (rightChanged) {
            this.right.write(batch, pose.right());
        }
        if (leftChanged || rightChanged || !pose.scale().equals(previous.scale())) {
            float factor = pose.left().lengthSquared() * pose.right().lengthSquared();
            // 非单位四元数的长度折入缩放。按最终传输值比较，不能仅比较 Java 的 scale。
            float previousFactor = previous == null ? 1 : previous.left().lengthSquared() * previous.right().lengthSquared();
            this.scale.write(batch, pose.scale(), previous == null ? null : previous.scale(), factor, previousFactor);
        }
    }

    private record Rotation(Axes xyz, GeyserFloatEntityProperty w) {
        void write(BatchPropertyUpdater batch, Quaternionf value) {
            Quaternionf unit = value.lengthSquared() > 1e-12f ? value.normalize() : Quaternionf.IDENTITY;
            batch.update(this.xyz.x(), unit.getX());
            batch.update(this.xyz.y(), -unit.getY());
            batch.update(this.xyz.z(), -unit.getZ());
            batch.update(this.w, unit.getW());
        }
    }

    private record Axes(GeyserFloatEntityProperty x, GeyserFloatEntityProperty y, GeyserFloatEntityProperty z) {
        void write(BatchPropertyUpdater batch, Vector3f value, @Nullable Vector3f previous) {
            this.write(batch, value, previous, 1, 1);
        }

        void write(BatchPropertyUpdater batch, Vector3f value, @Nullable Vector3f previous, float factor, float previousFactor) {
            float x = value.getX() * factor;
            float y = value.getY() * factor;
            float z = value.getZ() * factor;
            if (previous == null || Float.compare(x, previous.getX() * previousFactor) != 0) {
                batch.update(this.x, x);
            }
            if (previous == null || Float.compare(y, previous.getY() * previousFactor) != 0) {
                batch.update(this.y, y);
            }
            if (previous == null || Float.compare(z, previous.getZ() * previousFactor) != 0) {
                batch.update(this.z, z);
            }
        }
    }
}
