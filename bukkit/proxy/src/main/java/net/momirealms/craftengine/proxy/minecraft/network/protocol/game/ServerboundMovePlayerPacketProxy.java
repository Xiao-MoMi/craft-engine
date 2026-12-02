package net.momirealms.craftengine.proxy.minecraft.network.protocol.game;

import net.momirealms.craftengine.proxy.minecraft.network.protocol.PacketProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.network.protocol.game.ServerboundMovePlayerPacket")
public interface ServerboundMovePlayerPacketProxy extends PacketProxy {
    ServerboundMovePlayerPacketProxy INSTANCE = ASMProxyFactory.create(ServerboundMovePlayerPacketProxy.class);
    Class<?> POS = SparrowClass.find("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket$Pos");
    Class<?> ROT = SparrowClass.find("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket$Rot");
    Class<?> POS_ROT = SparrowClass.find("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket$PosRot");

    @MethodInvoker(name = "getX")
    double getX(Object target, double fallback);

    @MethodInvoker(name = "getY")
    double getY(Object target, double fallback);

    @MethodInvoker(name = "getZ")
    double getZ(Object target, double fallback);
}
