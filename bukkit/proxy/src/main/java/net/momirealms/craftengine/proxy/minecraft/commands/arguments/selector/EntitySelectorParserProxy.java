package net.momirealms.craftengine.proxy.minecraft.commands.arguments.selector;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.commands.arguments.selector.EntitySelectorParser")
public interface EntitySelectorParserProxy {
    EntitySelectorParserProxy INSTANCE = ASMProxyFactory.create(EntitySelectorParserProxy.class);

    @ConstructorInvoker
    Object newInstance(StringReader reader, boolean allowSelectors);

    @MethodInvoker(name = "parse")
    Object parse(Object target, boolean overridePermissions) throws CommandSyntaxException;
}
