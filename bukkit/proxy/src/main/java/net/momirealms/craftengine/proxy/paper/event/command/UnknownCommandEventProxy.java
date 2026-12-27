package net.momirealms.craftengine.proxy.paper.event.command;

import net.momirealms.craftengine.proxy.adventure.text.ComponentProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.event.command.UnknownCommandEvent;
import org.jetbrains.annotations.Nullable;

@ReflectionProxy(clazz = UnknownCommandEvent.class, activeIf = "has_patch=paper && min_version=1.20.6")
public interface UnknownCommandEventProxy {
    UnknownCommandEventProxy INSTANCE = ASMProxyFactory.create(UnknownCommandEventProxy.class);

    @Nullable
    @MethodInvoker(name = "message")
    Object message(Object target);

    @MethodInvoker(name = "message")
    void message(Object target, @Type(clazz = ComponentProxy.class) Object component);

    @Nullable
    @MethodInvoker(name = "getCommandSource", activeIf = "min_version=1.21.10")
    Object getCommandSource(Object target);
}
