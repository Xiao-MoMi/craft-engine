package net.momirealms.craftengine.proxy.minecraft.commands;

import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.commands.ServerPlayerSuggestionContext", activeIf = "min_version=26.4 && !has_patch=paper")
public interface ServerPlayerSuggestionContextProxy {
    ServerPlayerSuggestionContextProxy INSTANCE = ASMProxyFactory.create(ServerPlayerSuggestionContextProxy.class);

    @ConstructorInvoker
    Object newInstance(@Type(clazz = ServerPlayerProxy.class) Object player);
}
