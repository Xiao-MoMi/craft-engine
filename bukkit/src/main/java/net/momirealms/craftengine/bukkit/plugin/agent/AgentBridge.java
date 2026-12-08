package net.momirealms.craftengine.bukkit.plugin.agent;

import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Set;
import java.util.function.*;

public final class AgentBridge {
    public static Class<?> CUSTOM_BLOCK_STATE;
    public static Object STICKY_PISTON;
    public static final int DIRECT_PULL = 0;
    public static final int BEGIN_MOVE = 1;
    public static final int END_MOVE = 2;
    public static final int RESOLVE_STRUCTURE = 3;
    public static final int REJECT_ATTACHMENT = 4;
    public static volatile MethodHandle[] PISTON_CALLBACKS;
    public static MethodHandle VANILLA_PISTON_RESOLVE;
    public static BiPredicate<Object, Object> CUSTOM_BLOCK_MATCH;

    /** 注册表注入回调，由织入 Bootstrap#validate/DispenserRegistry 的 advice 触发（旧版本服务端） */
    public static Runnable REGISTRY_INJECTION;
    /** 区块数据预热回调（{world, chunkPos, protoChunk}），由织入 SerializableChunkData#read 的 advice 触发 */
    public static volatile Consumer<Object[]> CHUNK_DATA_WARMUP;
    public static volatile Consumer<Object[]> CHUNK_LIFECYCLE_START;
    public static volatile Function<Object, Object> CHUNK_LIFECYCLE_CONTEXT;
    public static volatile BiConsumer<Object, Object> CHUNK_LIFECYCLE_READ;
    public static volatile BiConsumer<Object, Object> CHUNK_LIFECYCLE_EMPTY;
    public static volatile Consumer<Object> CHUNK_LIFECYCLE_COMPLETE;
    public static volatile Consumer<Object[]> CHUNK_LIFECYCLE_RELEASE;
    /** 实体装备变化回调（entity, changed equipment map），由原版装备变化收集方法触发 */
    public static volatile BiConsumer<Object, Object> EQUIPMENT_CHANGE;
    /** 物品使用回调 */
    public static volatile ObjIntConsumer<Object> ITEM_USE;
    /** 世界实体追踪开始/结束回调（server level, entity） */
    public static volatile BiConsumer<Object, Object> ENTITY_ADDED_TO_WORLD;
    public static volatile BiConsumer<Object, Object> ENTITY_REMOVED_FROM_WORLD;
    private static final ThreadLocal<Object> ENTITY_CREATION_SOURCE = new ThreadLocal<>();
    public static volatile BiFunction<Object, Object, Object> CUSTOM_ENTITY_FACTORY;
    public static volatile Predicate<Object> MOB_GOALS_ALLOWED;
    public static volatile UnaryOperator<Set<?>> VANILLA_GOALS;
    /** 商人交易物品匹配回调（requirement, offered stack），返回 false 时拒绝原版匹配 */
    public static volatile BiPredicate<Object, Object> MERCHANT_ITEM_MATCH;
    /** 旧版商人交易匹配回调（{offer, first stack, second stack}），返回 false 时拒绝原版匹配 */
    public static volatile Predicate<Object[]> MERCHANT_OFFER_MATCH;

    private AgentBridge() {}

    public static void itemUse(Object entity, int action) {
        ObjIntConsumer<Object> callback = ITEM_USE;
        if (callback != null) {
            callback.accept(entity, action);
        }
    }

    public static boolean canTickMobGoals(Object mob) {
        Predicate<Object> callback = MOB_GOALS_ALLOWED;
        return callback == null || callback.test(mob);
    }

    public static Set<?> vanillaGoals(Set<?> goals) {
        UnaryOperator<Set<?>> callback = VANILLA_GOALS;
        return callback == null ? goals : callback.apply(goals);
    }

    public static Object selectEntityFactory(Object original, Object type) {
        Object source = ENTITY_CREATION_SOURCE.get();
        if (source != null) {
            // Consume the source before construction: nested spawns and passengers have their own identity.
            ENTITY_CREATION_SOURCE.remove();
            BiFunction<Object, Object, Object> callback = CUSTOM_ENTITY_FACTORY;
            if (callback != null) {
                Object replacement = callback.apply(type, source);
                if (replacement != null) {
                    return replacement;
                }
            }
        }
        return original;
    }

    public static Object enterEntityCreation(Object source) {
        Object previous = ENTITY_CREATION_SOURCE.get();
        ENTITY_CREATION_SOURCE.set(source);
        return previous;
    }

    public static Object createTeleportEntity(Object type, Object level, Object reason, Object source, MethodHandle create) throws Throwable {
        Object previous = enterEntityCreation(source);
        try {
            // Older versions take only the destination level. Keep the original factory checks in both cases.
            if (create.type().parameterCount() == 2) {
                return create.invoke(type, level);
            }
            return create.invoke(type, level, reason);
        } finally {
            exitEntityCreation(previous);
        }
    }

    public static void exitEntityCreation(Object previous) {
        if (previous == null) {
            ENTITY_CREATION_SOURCE.remove();
        } else {
            ENTITY_CREATION_SOURCE.set(previous);
        }
    }

    public static boolean resolvePistonStructure(Object resolver) throws Throwable {
        MethodHandle[] callbacks = PISTON_CALLBACKS;
        MethodHandle resolve = callbacks == null ? VANILLA_PISTON_RESOLVE : callbacks[RESOLVE_STRUCTURE];
        return (boolean) resolve.invokeExact(resolver);
    }

    static Class<?> inject(ClassLoader serverClassLoader, MethodHandles.Lookup lookup) {
        // Keep this class JDK-only: server advice cannot access the plugin's dependencies.
        // Define the same name in the server loader without Byte Buddy's Unsafe injection.
        try (InputStream input = AgentBridge.class.getResourceAsStream("/" + AgentBridge.class.getName().replace('.', '/') + ".class")) {
            if (input == null) throw new IllegalStateException("Missing agent bridge bytecode");
            byte[] bytes = input.readAllBytes();
            return (Class<?>) lookup.findVirtual(ClassLoader.class, "defineClass", MethodType.methodType(Class.class, String.class, byte[].class, int.class, int.class)).invoke(serverClassLoader, AgentBridge.class.getName(), bytes, 0, bytes.length);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to inject agent bridge", t);
        }
    }
}
