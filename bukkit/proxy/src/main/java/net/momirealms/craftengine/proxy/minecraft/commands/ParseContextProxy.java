package net.momirealms.craftengine.proxy.minecraft.commands;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.commands.ParseContext", activeIf = "min_version=26.4")
public interface ParseContextProxy {
    ParseContextProxy INSTANCE = ASMProxyFactory.create(ParseContextProxy.class);

    @MethodInvoker(name = "of", isStatic = true)
    Object of(@Type(clazz = CommandSourceStackProxy.class) Object stack);
}
