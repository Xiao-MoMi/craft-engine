package net.momirealms.craftengine.proxy.minecraft.server.level;

import net.momirealms.craftengine.proxy.minecraft.commands.arguments.EntityAnchorArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.util.PredictionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.AbstractContainerMenuProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.*;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Predicate;

@ReflectionProxy(name = "net.minecraft.server.level.ServerPlayer")
public interface ServerPlayerProxy extends PlayerProxy {
    ServerPlayerProxy INSTANCE = ASMProxyFactory.create(ServerPlayerProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.server.level.ServerPlayer");

    @MethodInvoker(name = "lookAt")
    void lookAt(Object target, @Type(clazz = EntityAnchorArgumentProxy.AnchorProxy.class) Object anchor, @Type(clazz = Vec3Proxy.class) Object position);

    @FieldGetter(name = "chunkLoader", activeIf = "has_patch=paper")
    Object getChunkLoader(Object target);

    @FieldGetter(name = "connection")
    Object getConnection(Object target);

    @MethodInvoker(name = "hasDisconnected")
    boolean hasDisconnected(Object target);

    @MethodInvoker(name = "initMenu")
    void initMenu(Object target, @Type(clazz = AbstractContainerMenuProxy.class) Object menu);

    @MethodInvoker(name = "nextContainerCounter")
    int nextContainerCounter(Object target);

    @MethodInvoker(name = "closeContainer")
    void closeContainer(Object target);

    @MethodInvoker(name = "drop", activeIf = "min_version=1.21.4 && max_version=26.2 && has_patch=paper")
    Object drop(Object target, @Type(clazz = ItemStackProxy.class) Object droppedItem, boolean dropAround, boolean traceItem, boolean callEvent, @Nullable Consumer<Item> entityOperation);

    @MethodInvoker(name = "drop", activeIf = "(min_version=1.20.3 && max_version=1.21.3) || (max_version=26.2 && !has_patch=paper)")
    Object drop$1(Object target, @Type(clazz = ItemStackProxy.class) Object droppedItem, boolean dropAround, boolean traceItem, boolean callEvent);

    @MethodInvoker(name = "drop", activeIf = "min_version=26.3 && !has_patch=paper")
    Object drop$2(Object target, @Type(clazz = ItemStackProxy.class) Object droppedItem, boolean thrownFromHand, @Type(clazz = PredictionProxy.class) Object prediction, boolean callEvent);

    @MethodInvoker(name = "getBukkitEntity")
    Player getBukkitEntity(Object target);

    @FieldGetter(name = "gameMode")
    Object getGameMode(Object target);

    @FieldSetter(name = "gameMode")
    void setGameMode(Object target, Object gameMode);

    @MethodInvoker(name = "getAdvancements")
    Object getAdvancements(Object target);

    @MethodInvoker(name = "getRecipeBook")
    Object getRecipeBook(Object target);

    @FieldGetter(name = "startingToFallPosition")
    Object getStartingToFallPosition(Object target);

    @MethodInvoker(name = "setMasked", optional = true)
    void setMasked(Object target, boolean masked);

    @MethodInvoker(name = "setMasked", optional = true)
    void setMasked(Object target, boolean masked, Predicate<? super Player> viewerPredicate);

    @MethodInvoker(name = "isMasked", optional = true)
    boolean isMasked(Object target);

    @MethodInvoker(name = "isMaskedFor", optional = true)
    boolean isMaskedFor(Object target, @Type(clazz = ServerPlayerProxy.class) Object viewer);

    @Nullable
    @MethodInvoker(name = "getMaskAlias", optional = true)
    String getMaskAlias(Object target);
}
