package net.momirealms.craftengine.proxy.minecraft.network.protocol.game;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.PacketProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket")
public interface ClientboundBlockEntityDataPacketProxy extends PacketProxy {
    ClientboundBlockEntityDataPacketProxy INSTANCE = ASMProxyFactory.create(ClientboundBlockEntityDataPacketProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket");

    @ConstructorInvoker
    Object newInstance(@Type(clazz = BlockPosProxy.class) Object pos, @Type(name = "net.minecraft.world.level.block.entity.BlockEntityType") Object type, @Type(clazz = CompoundTagProxy.class) Object tag);
}
