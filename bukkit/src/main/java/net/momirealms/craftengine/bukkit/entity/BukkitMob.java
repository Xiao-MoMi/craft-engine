package net.momirealms.craftengine.bukkit.entity;

import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.LivingEntity;
import net.momirealms.craftengine.core.entity.Mob;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.ai.navigation.PathNavigationProxy;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.jetbrains.annotations.Nullable;

public final class BukkitMob extends BukkitLivingEntity implements Mob {

    public BukkitMob(Object entity) {
        super(entity);
    }

    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        Object navigation = MobProxy.INSTANCE.getNavigation(minecraftEntity());
        Object path = PathNavigationProxy.INSTANCE.createPath(navigation, x, y, z, 0);
        return PathNavigationProxy.INSTANCE.moveTo(navigation, path, speed);
    }

    @Override
    public boolean isNavigationDone() {
        return PathNavigationProxy.INSTANCE.isDone(MobProxy.INSTANCE.getNavigation(minecraftEntity()));
    }

    @Override
    public void stopNavigation() {
        PathNavigationProxy.INSTANCE.stop(MobProxy.INSTANCE.getNavigation(minecraftEntity()));
    }

    @Override
    public @Nullable LivingEntity attackTarget() {
        Object target = MobProxy.INSTANCE.getTarget(minecraftEntity());
        if (target == null) {
            return null;
        }
        LivingEntity adapted = (LivingEntity) EntityUtils.adaptNMS(target);
        return adapted != null ? adapted : new BukkitLivingEntity(target);
    }

    @Override
    public boolean setAttackTarget(LivingEntity target) {
        return changeAttackTarget(target.minecraftEntity());
    }

    @Override
    public boolean clearAttackTarget() {
        return changeAttackTarget(null);
    }

    private boolean changeAttackTarget(@Nullable Object target) {
        if (VersionHelper.isOrAbove1_21_5 && VersionHelper.hasPaperPatch) {
            return MobProxy.INSTANCE.setTarget(minecraftEntity(), target, TargetReason.CUSTOM);
        }
        return MobProxy.INSTANCE.setTarget(minecraftEntity(), target, TargetReason.CUSTOM, true);
    }
}
