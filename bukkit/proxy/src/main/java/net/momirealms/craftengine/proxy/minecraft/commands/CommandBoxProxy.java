package net.momirealms.craftengine.proxy.minecraft.commands;

import com.mojang.brigadier.CommandDispatcher;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.CommandBox", activeIf = "min_version=26.4 && !has_patch=paper")
public interface CommandBoxProxy {
    CommandBoxProxy INSTANCE = ASMProxyFactory.create(CommandBoxProxy.class);

    @FieldGetter(name = "dispatcher")
    CommandDispatcher<Object> getDispatcher(Object target);
}
