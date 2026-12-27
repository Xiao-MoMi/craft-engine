package net.momirealms.craftengine.proxy.minecraft.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.List;

@ReflectionProxy(name = "net.minecraft.commands.Commands")
public interface CommandsProxy {
    CommandsProxy INSTANCE = ASMProxyFactory.create(CommandsProxy.class);

    @ConstructorInvoker(activeIf = "max_version=1.20.5 || (!has_patch=paper && max_version=26.3)")
    Object newInstance();

    @ConstructorInvoker(activeIf = "min_version=26.4 && !has_patch=paper")
    Object newInstance(CommandDispatcher<Object> dispatcher);

    @MethodInvoker(name = "getDispatcher", activeIf = "max_version=26.3")
    CommandDispatcher<Object> getDispatcher(Object target);

    @FieldGetter(name = "upstreamDispatcher", activeIf = "min_version=26.4 && has_patch=paper")
    CommandDispatcher<Object> upstreamDispatcher(Object target);

    @FieldGetter(name = "vanillaCommandNodes", activeIf = "has_patch=paper && max_version=1.20.4")
    List<CommandNode<Object>> vanillaCommandNodes(Object target);

    @MethodInvoker(name = "parseBox", activeIf = "min_version=26.4")
    Object parseBox(Object target);

    @MethodInvoker(name = "suggestionBox", activeIf = "min_version=26.4")
    Object suggestionBox(Object target);
}
