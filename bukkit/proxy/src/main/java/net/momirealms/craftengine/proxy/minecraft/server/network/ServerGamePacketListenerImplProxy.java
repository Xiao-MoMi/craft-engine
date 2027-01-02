package net.momirealms.craftengine.proxy.minecraft.server.network;

import io.netty.channel.SimpleChannelInboundHandler;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ServerboundUseItemOnPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldSetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.server.network.ServerGamePacketListenerImpl")
public interface ServerGamePacketListenerImplProxy extends ServerCommonPacketListenerImplProxy {
    ServerGamePacketListenerImplProxy INSTANCE = ASMProxyFactory.create(ServerGamePacketListenerImplProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.server.network.ServerGamePacketListenerImpl");

    @MethodInvoker(name = "tryPickItem", activeIf = "min_version=1.21.5 && has_patch=paper")
    void tryPickItem(Object target,
                     @Type(clazz = ItemStackProxy.class) Object item,
                     @Type(clazz = BlockPosProxy.class) Object pos,
                     @Type(clazz = EntityProxy.class) Object entity,
                     boolean includeData);

    @MethodInvoker(name = "tryPickItem", activeIf = "min_version=1.21.4 && (version=1.21.4 || !has_patch=paper)")
    void tryPickItem(Object target,
                     @Type(clazz = ItemStackProxy.class) Object item);

    @FieldGetter(name = "connection", activeIf = "max_version=1.20.1")
    SimpleChannelInboundHandler<Object> getConnection(Object target);

    @FieldSetter(name = "aboveGroundTickCount")
    void setAboveGroundTicks(Object target, int ticks);

    @FieldSetter(name = "aboveGroundVehicleTickCount")
    void setAboveGroundVehicleTicks(Object target, int ticks);

    @MethodInvoker(name = "handleUseItemOn")
    void handleUseItemOn(Object target, @Type(clazz = ServerboundUseItemOnPacketProxy.class) Object packet);
}
