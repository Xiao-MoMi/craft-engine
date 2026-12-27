package net.momirealms.craftengine.proxy.minecraft.commands;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.Nullable;

@ReflectionProxy(name = "net.minecraft.commands.CommandSourceStack")
public interface CommandSourceStackProxy {
    CommandSourceStackProxy INSTANCE = ASMProxyFactory.create(CommandSourceStackProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.commands.CommandSourceStack");

    @Nullable
    @MethodInvoker(name = "getBukkitSender")
    CommandSender getBukkitSender(Object target);

    @FieldGetter(name = "silent")
    boolean isSilent(Object target);

    @MethodInvoker(name = "getTextName")
    String getTextName(Object target);

    @Nullable
    @MethodInvoker(name = "getEntity")
    Object getEntity(Object target);

    @MethodInvoker(name = "getPosition")
    Object getPosition(Object target);

    @MethodInvoker(name = "getRotation")
    Object getRotation(Object target);

    @MethodInvoker(name = "getLevel")
    Object getLevel(Object target);

    @MethodInvoker(name = "getAnchor")
    Object getAnchor(Object target);
}
