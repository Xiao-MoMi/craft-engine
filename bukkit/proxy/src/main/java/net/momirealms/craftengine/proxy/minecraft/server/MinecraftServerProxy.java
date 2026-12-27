package net.momirealms.craftengine.proxy.minecraft.server;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.network.chat.ComponentProxy;
import net.momirealms.craftengine.proxy.minecraft.resources.ResourceKeyProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerLevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.*;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

@ReflectionProxy(name = "net.minecraft.server.MinecraftServer")
public interface MinecraftServerProxy {
    MinecraftServerProxy INSTANCE = ASMProxyFactory.create(MinecraftServerProxy.class);

    @MethodInvoker(name = "getServer", isStatic = true)
    Object getServer();

    @FieldGetter(name = "vanillaCommandDispatcher", activeIf = "!has_patch=paper || max_version=1.20.5")
    Object getVanillaCommandDispatcher(Object target);

    @MethodInvoker(name = "getCommands", activeIf = "!has_patch=paper || max_version=1.20.5")
    Object getCommands(Object target);

    @MethodInvoker(name = "services", activeIf = "min_version=1.21.9")
    Object services(Object target);

    @MethodInvoker(name = "getPackRepository")
    Object getPackRepository(Object target);

    @FieldGetter(name = "connection")
    Object getConnection(Object target);

    @FieldGetter(name = "scoreboard")
    Object getScoreboard(Object target);

    @MethodInvoker(name = "getRecipeManager")
    Object getRecipeManager(Object target);

    @MethodInvoker(name = "registryAccess")
    Object registryAccess(Object target);

    @MethodInvoker(name = "registries")
    Object registries(Object target);

    @MethodInvoker(name = "getLootData", activeIf = "max_version=1.20.4")
    Object getLootData(Object target);

    @MethodInvoker(name = "reloadableRegistries", activeIf = "min_version=1.20.5")
    Object reloadableRegistries(Object target);

    @MethodInvoker(name = "isUnderSpawnProtection")
    boolean isUnderSpawnProtection(Object target, @Type(clazz = ServerLevelProxy.class) Object level, @Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = PlayerProxy.class) Object player);

    @MethodInvoker(name = "getLevel")
    Object getLevel(Object target, @Type(clazz = ResourceKeyProxy.class) Object dimension);

    @MethodInvoker(name = "hasStopped")
    boolean hasStopped(Object target);

    @MethodInvoker(name = "isRunning")
    boolean isRunning(Object target);

    @FieldGetter(name = "structureTemplateManager")
    Object getStructureTemplateManager(Object target);

    @ReflectionProxy(name = "net.minecraft.server.MinecraftServer$ServerResourcePackInfo")
    interface ServerResourcePackInfoProxy {
        ServerResourcePackInfoProxy INSTANCE = ASMProxyFactory.create(ServerResourcePackInfoProxy.class);

        @ConstructorInvoker(activeIf = "min_version=1.20.3")
        Object newInstance(UUID id, String url, String hash, boolean isRequired, @Nullable @Type(clazz = ComponentProxy.class) Object prompt);

        @ConstructorInvoker(activeIf = "max_version=1.20.2")
        Object newInstance(String url, String hash, boolean isRequired, @Nullable @Type(clazz = ComponentProxy.class) Object prompt);
    }
}
