package net.momirealms.craftengine.bedrock.geyser.entity.display.model;

import net.momirealms.craftengine.bedrock.BedrockDisplayStyle;
import net.momirealms.craftengine.bedrock.geyser.entity.GeyserPropertyRegistration;
import net.momirealms.craftengine.bedrock.geyser.entity.display.DisplayPose;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.Appearance;
import net.momirealms.craftengine.bedrock.geyser.item.GeyserDyeProperties;
import org.cloudburstmc.math.imaginary.Quaternionf;
import org.cloudburstmc.math.vector.Vector3f;
import org.geysermc.geyser.api.entity.property.BatchPropertyUpdater;
import org.geysermc.geyser.api.entity.property.type.GeyserFloatEntityProperty;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.util.Identifier;
import org.jetbrains.annotations.Nullable;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.DISPLAY_DYE;

public final class ModelDisplayProperties {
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

    void orientation(BatchPropertyUpdater batch, float yaw, float pitch) {
        batch.update(this.yaw, yaw);
        batch.update(this.pitch, pitch);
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

    void write(
            BatchPropertyUpdater batch,
            DisplayPose pose,
            DisplayPose previous,
            int dyeColor,
            boolean dyeChanged,
            int interpolation,
            float duration,
            float delay
    ) {
        if (interpolation >= 0) {
            batch.update(this.interpolation, interpolation);
            batch.update(this.duration, duration);
            batch.update(this.delay, delay);
        }
        if (dyeChanged) {
            this.dye.write(batch, dyeColor);
        }
        if (previous == null || !pose.translation().equals(previous.translation())) {
            Vector3f position = pose.translation();
            batch.update(this.translation.x(), position.getX() * 16);
            batch.update(this.translation.y(), position.getY() * 16);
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
            Vector3f size = pose.scale();
            float factor = pose.left().lengthSquared() * pose.right().lengthSquared();
            batch.update(this.scale.x(), size.getX() * factor);
            batch.update(this.scale.y(), size.getY() * factor);
            batch.update(this.scale.z(), size.getZ() * factor);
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
            if (previous == null || value.getX() != previous.getX()) {
                batch.update(this.x, value.getX());
            }
            if (previous == null || value.getY() != previous.getY()) {
                batch.update(this.y, value.getY());
            }
            if (previous == null || value.getZ() != previous.getZ()) {
                batch.update(this.z, value.getZ());
            }
        }
    }
}
