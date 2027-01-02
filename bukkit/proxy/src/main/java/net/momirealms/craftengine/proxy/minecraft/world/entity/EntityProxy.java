package net.momirealms.craftengine.proxy.minecraft.world.entity;

import net.momirealms.craftengine.proxy.minecraft.world.damagesource.DamageSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.*;
import org.bukkit.entity.Entity;
import org.bukkit.projectiles.ProjectileSource;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@ReflectionProxy(name = "net.minecraft.world.entity.Entity")
public interface EntityProxy {
    EntityProxy INSTANCE = ASMProxyFactory.create(EntityProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.Entity");

    @FieldGetter(name = "tickCount")
    int tickCount(Object target);

    @FieldGetter(name = "ENTITY_COUNTER", isStatic = true, activeIf = "max_version=26.1.2")
    AtomicInteger getEntityCounter();

    @FieldGetter(name = "yRot")
    float getYRot(Object target);

    @FieldGetter(name = "xRot")
    float getXRot(Object target);

    @MethodInvoker(name = "getX")
    double getX(Object target);

    @MethodInvoker(name = "getY")
    double getY(Object target);

    @MethodInvoker(name = "getZ")
    double getZ(Object target);

    @FieldGetter(name = "xo")
    double getXo(Object target);

    @FieldSetter(name = "xo")
    void setXo(Object target, double xo);

    @FieldGetter(name = "yo")
    double getYo(Object target);

    @FieldSetter(name = "yo")
    void setYo(Object target, double yo);

    @FieldGetter(name = "zo")
    double getZo(Object target);

    @FieldSetter(name = "zo")
    void setZo(Object target, double zo);

    @FieldGetter(name = "uuid")
    UUID getUUID(Object target);

    @FieldSetter(name = "uuid")
    void setUUID(Object target, UUID uuid);

    @FieldGetter(name = "position")
    Object getPosition(Object target);

    @FieldGetter(name = "entityData")
    Object getEntityData(Object target);

    @FieldSetter(name = "entityData")
    void setEntityData(Object target, Object entityData);

    @FieldGetter(name = {"syncVelocity", "hurtMarked"})
    boolean getHurtMarked(Object target);

    @FieldSetter(name = {"syncVelocity", "hurtMarked"})
    void setHurtMarked(Object target, boolean hurtMarked);

    @FieldGetter(name = {"trackedEntity", "tracker"}, activeIf = "has_patch=paper")
    Object getTrackedEntity(Object target);

    @FieldSetter(name = {"trackedEntity", "tracker"}, activeIf = "has_patch=paper")
    void setTrackedEntity(Object target, Object trackedEntity);

    @MethodInvoker(name = "isInWater", activeIf = "min_version=26.4")
    boolean isInWater(Object target);

    @FieldGetter(name = "wasTouchingWater", activeIf = "max_version=26.3")
    boolean isWasTouchingWater(Object target);

    @FieldSetter(name = "wasTouchingWater", activeIf = "max_version=26.3")
    void setWasTouchingWater(Object target, boolean wasTouchingWater);

    @MethodInvoker(name = "getOnPos")
    Object getOnPos(Object target);

    @MethodInvoker(name = "getOnPosLegacy")
    Object getOnPosLegacy(Object target);

    @FieldGetter(name = "fallDistance", activeIf = "max_version=1.21.4")
    float getFallDistance$legacy(Object target);

    @FieldGetter(name = "fallDistance", activeIf = "min_version=1.21.5")
    double getFallDistance(Object target);

    @MethodInvoker(name = "getPassengerRidingPosition", activeIf = "min_version=1.20.2")
    Object getPassengerRidingPosition(Object target, @Type(clazz = EntityProxy.class) Object passenger);

    @MethodInvoker(name = "getMyRidingOffset", activeIf = "min_version=1.20.2 && max_version=1.20.4")
    float getMyRidingOffset(Object target, @Type(clazz = EntityProxy.class) Object vehicle);

    @MethodInvoker(name = "getMyRidingOffset", activeIf = "max_version=1.20.1")
    double getMyRidingOffset(Object target);

    @MethodInvoker(name = "getVehicleAttachmentPoint", activeIf = "min_version=1.20.5")
    Object getVehicleAttachmentPoint(Object target, @Type(clazz = EntityProxy.class) Object vehicle);

    @FieldGetter(name = "vehicle")
    Object getVehicle(Object target);

    @FieldGetter(name = "eyeHeight")
    float getEyeHeight(Object target);

    @MethodInvoker(name = "getEyeHeight")
    float getEyeHeight(Object target, @Type(clazz = PoseProxy.class) Object pose);

    @MethodInvoker(name = "getPassengersRidingOffset", activeIf = "max_version=1.20.1")
    double getPassengersRidingOffset(Object target);

    @MethodInvoker(name = "isIgnoringBlockTriggers")
    boolean isIgnoringBlockTriggers(Object target);

    @MethodInvoker(name = "isSpectator")
    boolean isSpectator(Object target);

    @MethodInvoker(name = "canSpawnSprintParticle")
    boolean canSpawnSprintParticle(Object target);

    @MethodInvoker(name = "isShiftKeyDown")
    boolean isShiftKeyDown(Object target);

    @MethodInvoker(name = "setDeltaMovement")
    void setDeltaMovement(Object target, double x, double y, double z);

    @MethodInvoker(name = "setDeltaMovement")
    void setDeltaMovement(Object target, @Type(clazz = Vec3Proxy.class) Object deltaMovement);

    @MethodInvoker(name = "setPos")
    void setPos(Object target, double x, double y, double z);

    @MethodInvoker(name = "blockPosition")
    Object getBlockPosition(Object target);

    @MethodInvoker(name = "getDeltaMovement")
    Object getDeltaMovement(Object target);

    @MethodInvoker(name = "getGravity", activeIf = "min_version=1.20.5")
    double getGravity(Object target);

    @MethodInvoker(name = "move")
    void move(Object target, @Type(clazz = MoverTypeProxy.class) Object type, @Type(clazz = Vec3Proxy.class) Object displacement);

    @MethodInvoker(name = "onGround")
    boolean onGround(Object target);

    @FieldGetter(name = "horizontalCollision")
    boolean horizontalCollision(Object target);

    @FieldGetter(name = "verticalCollision")
    boolean verticalCollision(Object target);

    @FieldGetter(name = "stuckSpeedMultiplier")
    Object getStuckSpeedMultiplier(Object target);

    @MethodInvoker(name = "getBbWidth")
    float getBbWidth(Object target);

    @MethodInvoker(name = "getSharedFlag")
    boolean getSharedFlag(Object target, int flag);

    @MethodInvoker(name = "damageSources")
    Object damageSources(Object target);

    @MethodInvoker(name = "hurt", activeIf = "max_version=1.21.1")
    boolean hurt$legacy(Object target, @Type(clazz = DamageSourceProxy.class) Object source, float damage);

    @MethodInvoker(name = "hurt", activeIf = "min_version=1.21.2")
    void hurt(Object target, @Type(clazz = DamageSourceProxy.class) Object source, float damage);

    @MethodInvoker(name = "causeFallDamage", activeIf = "max_version=1.21.4")
    boolean causeFallDamage(Object target, float fallDistance, float damageMultiplier, @Type(clazz = DamageSourceProxy.class) Object damageSource);

    @MethodInvoker(name = "causeFallDamage", activeIf = "min_version=1.21.5")
    boolean causeFallDamage(Object target, double fallDistance, float damageMultiplier, @Type(clazz = DamageSourceProxy.class) Object damageSource);

    @MethodInvoker(name = "getType")
    Object getType(Object target);

    @MethodInvoker(name = "getId")
    int getId(Object target);

    @MethodInvoker(name = "getBukkitEntity")
    Entity getBukkitEntity(Object target);

    @FieldSetter(name = "projectileSource")
    void setProjectileSource(Object target, ProjectileSource source);

    @MethodInvoker(name = "isRemoved")
    boolean isRemoved(Object target);

    @FieldGetter(name = "inWorld", activeIf = "min_version=1.20.3")
    boolean isInWorld(Object target);

    @FieldGetter(name = "blocksBuilding")
    boolean getBlocksBuilding(Object target);

    @FieldSetter(name = "blocksBuilding")
    void setBlocksBuilding(Object target, boolean blocksBuilding);

    @MethodInvoker(name = "getBoundingBox")
    Object getBoundingBox(Object target);

    @MethodInvoker(name = "setBoundingBox")
    void setBoundingBox(Object target, @Type(clazz = AABBProxy.class) Object box);

    @MethodInvoker(name = "setInvisible")
    void setInvisible(Object target, boolean invisible);

    @MethodInvoker(name = "setSilent")
    void setSilent(Object target, boolean silent);

    @MethodInvoker(name = "setInvulnerable", activeIf = "max_version=26.2")
    void setInvulnerable(Object target, boolean invulnerable);

    @MethodInvoker(name = "setPermanentlyInvulnerable", activeIf = "min_version=26.3")
    void setPermanentlyInvulnerable(Object target, boolean invulnerable);

    @FieldSetter(name = "noPhysics")
    void setNoPhysics(Object target, boolean noPhysics);

    @MethodInvoker(name = "getEncodeId")
    String getEncodeId(Object target);

    @MethodInvoker(name = "level")
    Object getLevel(Object target);

    @FieldSetter(name = "level")
    void setLevel(Object target, Object level);

    @MethodInvoker(name = "discard")
    void discard(Object target);

    @MethodInvoker(name = "isAlive")
    boolean isAlive(Object target);

    @MethodInvoker(name = "getEyeY")
    double getEyeY(Object target);

    @MethodInvoker(name = "isSilent")
    boolean isSilent(Object target);

    @MethodInvoker(name = "setRot")
    void setRot(Object target, float yRot, float xRot);

    @MethodInvoker(name = "setPose")
    void setPose(Object target, @Type(clazz = PoseProxy.class) Object pose);

    @MethodInvoker(name = "getEyePosition")
    Object getEyePosition(Object target);

    @MethodInvoker(name = "getLookAngle")
    Object getLookAngle(Object target);

    @MethodInvoker(name = "getPose")
    Object getPose(Object target);

    @ReflectionProxy(name = "net.minecraft.world.entity.Entity$RemovalReason")
    interface RemovalReasonProxy {
        RemovalReasonProxy INSTANCE = ASMProxyFactory.create(RemovalReasonProxy.class);
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.Entity$RemovalReason");
        Object DISCARDED = INSTANCE.getDiscarded();

        @FieldGetter(name = "DISCARDED", isStatic = true)
        Object getDiscarded();
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.Entity$MoveFunction")
    interface MoveFunctionProxy {
        Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.Entity$MoveFunction");
    }
}
