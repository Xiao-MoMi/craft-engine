package net.momirealms.craftengine.proxy.bukkit.craftbukkit;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.bukkit.craftbukkit.CraftServer")
public interface CraftServerProxy {
    CraftServerProxy INSTANCE = ASMProxyFactory.create(CraftServerProxy.class);

    @FieldGetter(name = "playerList")
    Object getPlayerList(Object target);

    @MethodInvoker(name = "getCommandMap")
    Object getCommandMap(Object target);

    @MethodInvoker(name = "syncCommands", activeIf = "!has_patch=paper || max_version=1.20.5")
    void syncCommands(Object target);
}
