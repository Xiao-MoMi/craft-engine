package net.momirealms.craftengine.proxy.minecraft.world;

import net.momirealms.craftengine.proxy.minecraft.world.entity.ContainerUserProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;
import org.bukkit.Location;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

@ReflectionProxy(name = "net.minecraft.world.Container")
public interface ContainerProxy extends ClearableProxy {
    ContainerProxy INSTANCE = ASMProxyFactory.create(ContainerProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.Container");

    @MethodInvoker(name = "getCurrentRecipe", activeIf = "max_version=1.20.6")
    Object getCurrentRecipe(Object target);

    @MethodInvoker(name = "getContainerSize")
    int getContainerSize(Object target);

    @MethodInvoker(name = "isEmpty")
    boolean isEmpty(Object target);

    @MethodInvoker(name = "getItem")
    Object getItem(Object target, int index);

    @MethodInvoker(name = "removeItem")
    Object removeItem(Object target, int index, int count);

    @MethodInvoker(name = "removeItemNoUpdate")
    Object removeItemNoUpdate(Object target, int index);

    @MethodInvoker(name = "setItem")
    void setItem(Object target, int index, @Type(clazz = ItemStackProxy.class) Object item);

    @MethodInvoker(name = "getMaxStackSize")
    int getMaxStackSize(Object target);

    @MethodInvoker(name = "getMaxStackSize", activeIf = "min_version=1.20.5")
    int getMaxStackSize(Object target, @Type(clazz = ItemStackProxy.class) Object item);

    @MethodInvoker(name = "setMaxStackSize")
    void setMaxStackSize(Object target, int size);

    @MethodInvoker(name = "setChanged")
    void setChanged(Object target);

    @MethodInvoker(name = "stillValid")
    boolean stillValid(Object target, @Type(clazz = PlayerProxy.class) Object player);

    @MethodInvoker(name = "startOpen", activeIf = "max_version=1.21.8")
    void startOpen$legacy(Object target, @Type(clazz = PlayerProxy.class) Object player);

    @MethodInvoker(name = "startOpen", activeIf = "min_version=1.21.9")
    void startOpen(Object target, @Type(clazz = ContainerUserProxy.class) Object user);

    @MethodInvoker(name = "stopOpen", activeIf = "max_version=1.21.8")
    void stopOpen$legacy(Object target, @Type(clazz = PlayerProxy.class) Object player);

    @MethodInvoker(name = "stopOpen", activeIf = "min_version=1.21.9")
    void stopOpen(Object target, @Type(clazz = ContainerUserProxy.class) Object user);

    @MethodInvoker(name = "canPlaceItem")
    boolean canPlaceItem(Object target, int slot, @Type(clazz = ItemStackProxy.class) Object item);

    @MethodInvoker(name = "canTakeItem")
    boolean canTakeItem(Object target, @Type(clazz = ContainerProxy.class) Object destination, int slot, @Type(clazz = ItemStackProxy.class) Object item);

    @MethodInvoker(name = "hasAnyMatching")
    boolean hasAnyMatching(Object target, Predicate<Object> predicate);

    @Nullable
    @MethodInvoker(name = "getLocation")
    Location getLocation(Object target);
}
