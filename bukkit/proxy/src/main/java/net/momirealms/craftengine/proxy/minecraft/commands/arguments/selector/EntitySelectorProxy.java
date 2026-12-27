package net.momirealms.craftengine.proxy.minecraft.commands.arguments.selector;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceStackProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.List;

@ReflectionProxy(name = "net.minecraft.commands.arguments.selector.EntitySelector")
public interface EntitySelectorProxy {
    EntitySelectorProxy INSTANCE = ASMProxyFactory.create(EntitySelectorProxy.class);

    @MethodInvoker(name = "findSinglePlayer")
    Object findSinglePlayer(Object target, @Type(clazz = CommandSourceStackProxy.class) Object source) throws CommandSyntaxException;

    @MethodInvoker(name = "findPlayers")
    List<?> findPlayers(Object target, @Type(clazz = CommandSourceStackProxy.class) Object source) throws CommandSyntaxException;

    @MethodInvoker(name = "findEntities")
    List<?> findEntities(Object target, @Type(clazz = CommandSourceStackProxy.class) Object source) throws CommandSyntaxException;
}
