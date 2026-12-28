package net.momirealms.craftengine.proxy.paper.command;

import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceStackProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.command.CommandSender;

@ReflectionProxy(name = "io.papermc.paper.command.brigadier.CommandSourceStackSuggestionContext", activeIf = "has_patch=paper && min_version=26.4")
public interface CommandSourceStackSuggestionContextProxy {
    CommandSourceStackSuggestionContextProxy INSTANCE = ASMProxyFactory.create(CommandSourceStackSuggestionContextProxy.class);

    @MethodInvoker(name = "from", isStatic = true)
    Object from(CommandSender sender, @Type(clazz = CommandSourceStackProxy.class) Object stack);
}
