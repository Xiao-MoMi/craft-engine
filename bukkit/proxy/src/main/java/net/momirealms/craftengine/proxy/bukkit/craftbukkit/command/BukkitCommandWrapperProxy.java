package net.momirealms.craftengine.proxy.bukkit.craftbukkit.command;

import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftServerProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.command.Command;

import java.util.function.Predicate;

@ReflectionProxy(name = "org.bukkit.craftbukkit.command.BukkitCommandWrapper", activeIf = "min_version=26.4 && !has_patch=paper")
public interface BukkitCommandWrapperProxy {
    BukkitCommandWrapperProxy INSTANCE = ASMProxyFactory.create(BukkitCommandWrapperProxy.class);

    @ConstructorInvoker
    Predicate<Object> newInstance(@Type(clazz = CraftServerProxy.class) Object server, Command command);
}
