package net.momirealms.craftengine.bedrock.geyser.entity.display.model;

import net.momirealms.craftengine.bedrock.geyser.entity.display.DisplayPose;
import net.momirealms.craftengine.bedrock.geyser.entity.display.model.GeyserModelDisplayManager.Appearance;
import org.cloudburstmc.math.imaginary.Quaternionf;
import org.cloudburstmc.math.vector.Vector3f;

final class DisplayHeadTransform {
    private static final Vector3f FORWARD = Vector3f.UNIT_Z.negate();

    private DisplayPose current;
    private DisplayPose from;
    private DisplayPose target;
    private int elapsed;
    private int duration;

    private Appearance appearance;
    private Quaternionf itemRotation;
    private Vector3f itemCenter;
    private float yaw;
    private float pitch;

    private Vector3f offset;
    private float heading;
    private float scale;

    DisplayHeadTransform(DisplayPose pose) {
        this.current = pose;
        this.target = pose;
    }

    void target(DisplayPose pose, int duration, int delay, boolean restart, boolean snap) {
        if (snap || duration == 0) {
            this.from = null;
        } else if (restart || (this.from != null && !pose.equals(this.target))) {
            this.from = this.current.equals(pose) ? null : this.current;
            this.elapsed = restart ? -delay : 0;
        }
        this.target = pose;
        this.duration = duration;
        this.sample();
    }

    void tick() {
        if (this.from != null) {
            this.elapsed++;
            this.sample();
        }
    }

    private void sample() {
        if (this.from == null || this.elapsed >= this.duration) {
            this.current = this.target;
            this.from = null;
        } else if (this.elapsed > 0) {
            this.current = this.from.interpolate(this.target, (float) this.elapsed / this.duration);
        } else {
            return;
        }
        this.offset = null;
    }

    boolean updatePlacement(Appearance appearance, float yaw, float pitch) {
        if (this.appearance != appearance) {
            this.updateItemTransform(appearance);
        } else if (this.offset != null && this.yaw == yaw && this.pitch == pitch) {
            return false;
        }
        this.yaw = yaw;
        this.pitch = pitch;
        this.calculate();
        return true;
    }

    private void updateItemTransform(Appearance appearance) {
        // 将手持模型的基岩像素与欧拉角还原到 Java 物品坐标，头颅中心低于物品原点四个像素。
        this.appearance = appearance;
        Vector3f rotation = appearance.rotation();
        this.itemRotation = Quaternionf.fromAngleDegAxis(-rotation.getX(), Vector3f.UNIT_X)
                .mul(Quaternionf.fromAngleDegAxis(-rotation.getY(), Vector3f.UNIT_Y))
                .mul(Quaternionf.fromAngleDegAxis(rotation.getZ(), Vector3f.UNIT_Z));
        this.itemCenter = this.itemRotation.rotate(Vector3f.from(0, -0.25f * appearance.scale().getY(), 0))
                .add(appearance.translation().mul(-1f / 16, 1f / 16, 1f / 16));
    }

    private void calculate() {
        DisplayPose pose = this.current;
        Quaternionf world = Quaternionf.fromAngleDegAxis(-this.yaw, Vector3f.UNIT_Y).mul(Quaternionf.fromAngleDegAxis(this.pitch, Vector3f.UNIT_X));
        float factor = pose.left().lengthSquared() * pose.right().lengthSquared();
        if (factor < 1e-8f) {
            this.offset = world.rotate(pose.translation());
            this.heading = this.yaw;
            this.scale = 0;
            return;
        }
        Vector3f localOffset = pose.left().rotate(pose.right().rotate(this.itemCenter).mul(pose.scale())).mul(factor);
        Vector3f facing = world.mul(pose.left()).mul(pose.right()).mul(this.itemRotation).rotate(FORWARD);
        this.heading = (float) Math.toDegrees(Math.atan2(-facing.getX(), facing.getZ()));

        // 玩家头实体的原点在底部，仅支持水平朝向与统一缩放。
        Vector3f size = pose.scale().mul(this.appearance.scale()).abs();
        this.scale = (size.getX() + size.getY() + size.getZ()) * factor / 3;
        this.offset = world.rotate(pose.translation().add(localOffset)).down(this.scale * 0.25f);
    }

    Vector3f offset() {
        return this.offset;
    }

    float heading() {
        return this.heading;
    }

    float scale() {
        return this.scale;
    }
}
