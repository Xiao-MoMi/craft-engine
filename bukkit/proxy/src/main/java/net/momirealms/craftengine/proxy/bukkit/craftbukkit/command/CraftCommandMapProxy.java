package net.momirealms.craftengine.proxy.bukkit.craftbukkit.command;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;

import java.util.Map;

@ReflectionProxy(name = "org.bukkit.craftbukkit.command.CraftCommandMap", activeIf = "!has_patch=paper || max_version=1.20.5")
public interface CraftCommandMapProxy {
    CraftCommandMapProxy INSTANCE = ASMProxyFactory.create(CraftCommandMapProxy.class);

    @MethodInvoker(name = "getKnownCommands")
    Map<String, Command> getKnownCommands(CommandMap target);
}
