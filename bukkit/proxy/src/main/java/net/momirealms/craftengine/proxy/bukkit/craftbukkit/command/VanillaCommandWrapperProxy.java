package net.momirealms.craftengine.proxy.bukkit.craftbukkit.command;

import com.mojang.brigadier.tree.CommandNode;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandsProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

@ReflectionProxy(name = "org.bukkit.craftbukkit.command.VanillaCommandWrapper")
public interface VanillaCommandWrapperProxy {
    VanillaCommandWrapperProxy INSTANCE = ASMProxyFactory.create(VanillaCommandWrapperProxy.class);

    @ConstructorInvoker(activeIf = "!has_patch=paper || max_version=1.20.5")
    Command newInstance(@Type(clazz = CommandsProxy.class) Object commands, CommandNode<Object> node);

    @MethodInvoker(name = "getListener", isStatic = true)
    Object getListener(CommandSender sender);
}
