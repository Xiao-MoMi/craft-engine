package net.momirealms.craftengine.bukkit.plugin.agent;

import cn.gtemc.reflection.ImplLookupGetter;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.BukkitEntityManager;
import net.momirealms.craftengine.bukkit.entity.ConfiguredGoalSet;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import net.momirealms.craftengine.bukkit.entity.projectile.BukkitProjectileManager;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitChunkLifecycle;
import net.momirealms.craftengine.bukkit.world.BukkitWorldManager;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.ReflectionUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.core.component.DataComponentExactPredicateProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.trading.ItemCostProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.trading.MerchantOfferProxy;
import net.momirealms.sparrow.reflection.SReflection;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import org.bukkit.Bukkit;
import org.bukkit.entity.*;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.*;

public final class RuntimePatcher {
    private static Instrumentation instrumentation;
    private static Class<?> injectedBridge;
    private static volatile boolean equipmentChangeHookInstalled;
    private static Field pistonMovementCallback;
    private static volatile boolean entityWorldHookInstalled;
    private static volatile boolean merchantItemMatchHookInstalled;
    private static boolean chunkCacheAvailabilityChecked;
    private static String lifecycleCacheUnavailableReason = "requires the Paper loader and compatible Moonrise hooks";

    private RuntimePatcher() {}

    public static void patch(BukkitCraftEngine plugin) throws Exception {
        boolean registryInjection = !isDatapackDiscoveryAvailable();
        boolean chunkDataWarmup = VersionHelper.hasPaperPatch && VersionHelper.isOrAbove1_21_4;
        if (!chunkDataWarmup) {
            lifecycleCacheUnavailableReason = "requires Paper 1.21.4+";
        }
        if (registryInjection) {
            Class<?> bridge = injectBridge();
            Instrumentation inst = instrumentation();
            bridge.getField("REGISTRY_INJECTION").set(null, (Runnable) () -> {
                try {
                    plugin.injectRegistries();
                    inst.removeTransformer(BlocksAgent.transformer);
                } catch (Throwable t) {
                    plugin.logger().warn("Failed to inject registries", t);
                }
            });
            BlocksAgent.install(inst);
        }

        if (chunkDataWarmup) {
            try {
                Class<?> bridge = injectBridge();
                BukkitChunkLifecycle.initialize();
                bridge.getField("CHUNK_LIFECYCLE_START").set(null, (Consumer<Object[]>) BukkitChunkLifecycle::start);
                bridge.getField("CHUNK_LIFECYCLE_CONTEXT").set(null, (Function<Object, Object>) BukkitChunkLifecycle::context);
                bridge.getField("CHUNK_LIFECYCLE_READ").set(null, (BiConsumer<Object, Object>) BukkitChunkLifecycle::read);
                bridge.getField("CHUNK_LIFECYCLE_EMPTY").set(null, (BiConsumer<Object, Object>) BukkitChunkLifecycle::empty);
                bridge.getField("CHUNK_LIFECYCLE_COMPLETE").set(null, (Consumer<Object>) BukkitChunkLifecycle::complete);
                bridge.getField("CHUNK_LIFECYCLE_RELEASE").set(null, (Consumer<Object[]>) BukkitChunkLifecycle::release);
                ChunkLifecycleAgent.install(instrumentation(), Bukkit.class.getClassLoader());
                plugin.logger().info("Moonrise lifecycle chunk cache hooks installed");
            } catch (Throwable t) {
                lifecycleCacheUnavailableReason = "could not install Moonrise hooks: " + t;
            }
        }
        if (chunkDataWarmup && !ChunkLifecycleAgent.installed()) {
            try {
                Class<?> bridge = injectBridge();
                bridge.getField("CHUNK_DATA_WARMUP").set(null, (Consumer<Object[]>) BukkitWorldManager::onChunkDataRead);
                plugin.logger().info("Patching the server...");
                ChunkLoadWarmupAgent.install(instrumentation());
            } catch (Throwable t) {
                lifecycleCacheUnavailableReason += "; asynchronous warmup is also unavailable, using synchronous chunk reads: " + t;
            }
        }

        if (Config.correctPistonMovementPrediction()) {
            try {
                Class<?> bridge = injectBridge();
                Field callback = bridge.getField("PISTON_CALLBACKS");
                Class<?> pistonClass = SparrowClass.find(false, Bukkit.class.getClassLoader(), "net.minecraft.world.level.block.piston.PistonBaseBlock");
                PistonMovementAgent.install(instrumentation(), pistonClass, bridge);
                pistonMovementCallback = callback;
            } catch (Throwable t) {
                plugin.logger().warn("Failed to install piston movement prediction correction", t);
            }
        }
    }

    public static void checkChunkCacheAvailability(BukkitCraftEngine plugin) {
        if (chunkCacheAvailabilityChecked) {
            return;
        }
        chunkCacheAvailabilityChecked = true;
        if (!ChunkLifecycleAgent.installed()) {
            plugin.logger().warn("Lifecycle chunk cache unavailable: " + lifecycleCacheUnavailableReason + "; using timed caching for this startup");
        }
    }

    private static Class<?> injectBridge() {
        if (injectedBridge == null) {
            ClassLoader serverClassLoader = Bukkit.class.getClassLoader();
            injectedBridge = AgentBridge.inject(serverClassLoader, ReflectionUtils.LOOKUP);
        }
        return injectedBridge;
    }

    private static Instrumentation instrumentation() {
        if (instrumentation == null) {
            instrumentation = ReflectionUtils.JNI_IS_AVAILABLE ? ImplLookupGetter.INSTRUMENTATION : ByteBuddyAgent.install();
        }
        return instrumentation;
    }

    public static void installCustomEntityHook() {
        try {
            Class<?> bridge = injectBridge();
            CustomEntityAgent.install(instrumentation(), EntityTypeProxy.EntityFactoryProxy.CLASS);
            bridge.getField("MOB_GOALS_ALLOWED").set(null, (Predicate<Object>) BukkitEntityManager.instance()::canTickMobGoals);
            bridge.getField("VANILLA_GOALS").set(null, (UnaryOperator<Set<?>>) ConfiguredGoalSet::vanillaGoals);
            bridge.getField("CUSTOM_ENTITY_FACTORY")
                    .set(null, (BiFunction<Object, Object, Object>) BukkitEntityManager::selectCustomFactory);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not install the custom entity construction hook", e);
        }
    }

    public static void clearCustomEntityHook() {
        if (injectedBridge == null) {
            return;
        }
        try {
            injectedBridge.getField("CUSTOM_ENTITY_FACTORY").set(null, null);
            injectedBridge.getField("MOB_GOALS_ALLOWED").set(null, null);
            injectedBridge.getField("VANILLA_GOALS").set(null, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not detach the custom entity factory", e);
        }
    }

    public static void installEquipmentChangeHook(BukkitCraftEngine plugin) {
        if (!requiresEquipmentChangeHook()) return;
        if (equipmentChangeHookInstalled) return;
        synchronized (RuntimePatcher.class) {
            if (equipmentChangeHookInstalled) return;
            try {
                Class<?> bridge = injectBridge();
                bridge.getField("EQUIPMENT_CHANGE").set(null, (BiConsumer<Object, Object>) (entity, rawChanges) -> {
                    if (rawChanges instanceof Map<?, ?> changes) {
                        plugin.entityManager().handleEquipmentChanges(entity, changes);
                    }
                });
                if (!EquipmentChangeAgent.install(instrumentation())) {
                    plugin.logger().warn("Could not find vanilla's equipment change method; equipment changes cannot be tracked on this server");
                    return;
                }
                equipmentChangeHookInstalled = true;
            } catch (Throwable t) {
                plugin.logger().warn("Failed to hook vanilla equipment changes; equipment changes cannot be tracked on this server", t);
            }
        }
    }

    public static void enablePistonMovementCallbacks(BukkitCraftEngine plugin) {
        if (pistonMovementCallback == null) {
            return;
        }
        try {
            pistonMovementCallback.set(null, PistonMovementAgent.createCallbacks(instrumentation(), injectedBridge));
        } catch (Throwable t) {
            plugin.logger().warn("Failed to enable piston movement prediction callbacks", t);
        }
    }

    public static void clearPistonMovementCallback(BukkitCraftEngine plugin) {
        if (pistonMovementCallback != null) {
            try {
                pistonMovementCallback.set(null, null);
            } catch (IllegalAccessException e) {
                plugin.logger().warn("Failed to clear piston movement prediction correction", e);
            }
        }
    }

    public static synchronized void installEntityWorldHook(BukkitCraftEngine plugin) {
        if (VersionHelper.hasPaperPatch) return;
        try {
            Class<?> bridge = injectBridge();
            if (!entityWorldHookInstalled) {
                Class<?> callbacks = SparrowClass.find("net.minecraft.server.level.ServerLevel$EntityCallbacks");
                Field worldField = Arrays.stream(callbacks.getDeclaredFields())
                        .filter(field -> !Modifier.isStatic(field.getModifiers()) && field.getType() == ServerLevelProxy.CLASS)
                        .findFirst().orElseThrow(() -> new IllegalStateException("Could not find the entity callback's world"));
                String addMethod = SReflection.getRemapper().remapMethodName(callbacks, "onTrackingStart", EntityProxy.CLASS);
                String removeMethod = SReflection.getRemapper().remapMethodName(callbacks, "onTrackingEnd", EntityProxy.CLASS);
                if (!EntityWorldAgent.install(instrumentation(), callbacks, EntityProxy.CLASS, worldField, addMethod, removeMethod)) {
                    plugin.logger().warn("Could not hook entity world tracking; Spigot entity add/remove callbacks are unavailable");
                    return;
                }
                entityWorldHookInstalled = true;
            }
            bridge.getField("ENTITY_ADDED_TO_WORLD").set(null, (BiConsumer<Object, Object>) (world, entity) ->
                    handleEntityWorldChange(plugin, entity, true));
            bridge.getField("ENTITY_REMOVED_FROM_WORLD").set(null, (BiConsumer<Object, Object>) (world, entity) ->
                    handleEntityWorldChange(plugin, entity, false));
        } catch (Throwable t) {
            plugin.logger().warn("Failed to hook entity world tracking; Spigot entity add/remove callbacks are unavailable", t);
        }
    }

    private static void handleEntityWorldChange(BukkitCraftEngine plugin, Object entity, boolean added) {
        try {
            Entity bukkitEntity = EntityProxy.INSTANCE.getBukkitEntity(entity);
            if (bukkitEntity instanceof LivingEntity livingEntity && !(livingEntity instanceof Player)) {
                if (Config.enableEntityTracking()) {
                    if (added) {
                        if (Config.shouldTrackEntity(EntityUtils.getEntityType(livingEntity))) {
                            plugin.entityManager().trackLivingEntity((net.momirealms.craftengine.core.entity.LivingEntity) BukkitAdaptor.adapt(livingEntity));
                        }
                    } else {
                        plugin.entityManager().untrackLivingEntity(livingEntity.getUniqueId(), false);
                    }
                }
            } else if (bukkitEntity instanceof ItemDisplay itemDisplay) {
                if (added) {
                    plugin.furnitureManager().handleFurnitureEntityAdded(itemDisplay);
                } else if (EntityProxy.INSTANCE.isRemoved(entity)) {
                    // 仅处理 /kill
                    plugin.furnitureManager().unloadFurnitureFromEntity(itemDisplay, false);
                }
            } else if (bukkitEntity instanceof Projectile projectile) {
                BukkitProjectileManager manager = (BukkitProjectileManager) plugin.projectileManager();
                if (added) manager.handleProjectileLoad(projectile, false);
                else manager.handleProjectileUnload(projectile);
            } else if (added) {
                if (BukkitFurnitureManager.COLLISION_ENTITY_CLASS.isInstance(bukkitEntity)) {
                    plugin.furnitureManager().removeCopiedColliderEntity(bukkitEntity);
                }
            } else if (CraftEngineFurniture.isCollisionEntity(bukkitEntity)) {
                plugin.furnitureManager().unregisterColliderEntity(bukkitEntity);
            }
        } catch (Throwable t) {
            plugin.logger().warn("Failed to handle entity world change", t);
        }
    }

    public static void clearEntityWorldCallbacks(BukkitCraftEngine plugin) {
        if (injectedBridge == null || !entityWorldHookInstalled) return;
        try {
            injectedBridge.getField("ENTITY_ADDED_TO_WORLD").set(null, null);
            injectedBridge.getField("ENTITY_REMOVED_FROM_WORLD").set(null, null);
        } catch (ReflectiveOperationException e) {
            plugin.logger().warn("Failed to clear entity world callbacks", e);
        }
    }

    public static void installMerchantItemMatchHook(BukkitCraftEngine plugin) {
        if (merchantItemMatchHookInstalled) return;
        synchronized (RuntimePatcher.class) {
            if (merchantItemMatchHookInstalled) return;
            try {
                boolean modern = VersionHelper.isOrAbove1_20_5;
                Class<?> targetClass = modern ? ItemCostProxy.CLASS : MerchantOfferProxy.CLASS;
                Class<?> bridge = injectBridge();
                String legacyMethodName;
                if (modern) {
                    bridge.getField("MERCHANT_ITEM_MATCH").set(null, (BiPredicate<Object, Object>) RuntimePatcher::matchesModernMerchantCost);
                    legacyMethodName = null;
                } else {
                    bridge.getField("MERCHANT_OFFER_MATCH").set(null, (Predicate<Object[]>) RuntimePatcher::matchesLegacyMerchantOffer);
                    legacyMethodName = SReflection.getRemapper().remapMethodName(targetClass, "satisfiedBy", ItemStackProxy.CLASS, ItemStackProxy.CLASS);
                }
                if (!MerchantItemMatchAgent.install(instrumentation(), targetClass, ItemStackProxy.CLASS, legacyMethodName)) {
                    bridge.getField(modern ? "MERCHANT_ITEM_MATCH" : "MERCHANT_OFFER_MATCH").set(null, null);
                    plugin.logger().warn("Could not find vanilla's merchant item matching method; custom items can still be used in unconstrained vanilla trades");
                    return;
                }
                merchantItemMatchHookInstalled = true;
            } catch (Throwable t) {
                plugin.logger().warn("Failed to hook vanilla merchant item matching; custom items can still be used in unconstrained vanilla trades", t);
            }
        }
    }

    private static boolean matchesModernMerchantCost(Object requirement, Object offeredStack) {
        if (ItemStackUtils.wrap(offeredStack).customId().isEmpty()) return true;
        Object components = ItemCostProxy.INSTANCE.getComponents(requirement);
        return !DataComponentExactPredicateProxy.INSTANCE.alwaysMatches(components);
    }

    private static boolean matchesLegacyMerchantCost(Object requirement, Object offeredStack) {
        if (ItemStackUtils.wrap(offeredStack).customId().isEmpty()) return true;
        Object tag = ItemStackProxy.INSTANCE.getTag(requirement);
        return tag != null && !CompoundTagProxy.INSTANCE.getTags(tag).isEmpty();
    }

    private static boolean matchesLegacyMerchantOffer(Object[] args) {
        Object offer = args[0];
        return matchesLegacyMerchantCost(MerchantOfferProxy.INSTANCE.getCostA(offer), args[1]) && matchesLegacyMerchantCost(MerchantOfferProxy.INSTANCE.getCostB(offer), args[2]);
    }

    private static boolean requiresEquipmentChangeHook() {
        return !VersionHelper.hasPaperPatch || !VersionHelper.isOrAbove1_21_4;
    }

    public static boolean isDatapackDiscoveryAvailable() {
        try {
            Class<?> eventsClass = Class.forName("io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents");
            eventsClass.getField("DATAPACK_DISCOVERY");
            return true;
        } catch (ClassNotFoundException | NoSuchFieldException e) {
            return false;
        }
    }
}
