package net.momirealms.craftengine.bukkit.entity.goal;

import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.RegistryUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Predicate;

record GoalEntityFilter(Class<?> searchType, Predicate<Object> matches) {
    private static final Key PLAYER = Key.of("minecraft:player");

    static GoalEntityFilter of(Key id) {
        Object registry = BuiltInRegistriesProxy.ENTITY_TYPE;
        Object key = KeyUtils.toIdentifier(id);
        if (RegistryProxy.INSTANCE.keySet(registry).contains(key)) {
            Object type = RegistryUtils.getRegistryValue(registry, key);
            return new GoalEntityFilter(PLAYER.equals(id) ? PlayerProxy.CLASS : LivingEntityProxy.CLASS, entity -> EntityProxy.INSTANCE.getType(entity) == type);
        }
        String savedId = id.asString();
        return new GoalEntityFilter(LivingEntityProxy.CLASS, entity -> savedId.equals(BukkitEntityManager.instance().getCustomIdOrNull(entity)));
    }

    Object modernSelector() {
        MethodHandle predicate = ModernSelector.TEST.bindTo(this.matches);
        return MethodHandleProxies.asInterfaceInstance(ModernSelector.TYPE, MethodHandles.dropArguments(predicate, 1, Object.class));
    }

    private static final class ModernSelector {
        private static final Class<?> TYPE = SparrowClass.find("net.minecraft.world.entity.ai.targeting.TargetingConditions$Selector");
        private static final MethodHandle TEST;

        static {
            try {
                TEST = MethodHandles.publicLookup().findVirtual(Predicate.class, "test", MethodType.methodType(boolean.class, Object.class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }
}
