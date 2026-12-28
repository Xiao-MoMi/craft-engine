package net.momirealms.craftengine.proxy.minecraft.network.protocol.game;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.PacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.entity.SignTextSlotProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket")
public interface ClientboundOpenSignEditorPacketProxy extends PacketProxy {
    ClientboundOpenSignEditorPacketProxy INSTANCE = ASMProxyFactory.create(ClientboundOpenSignEditorPacketProxy.class);

    @ConstructorInvoker(activeIf = "max_version=26.2")
    Object newInstance(@Type(clazz = BlockPosProxy.class) Object pos, boolean front);

    @ConstructorInvoker(activeIf = "min_version=26.3")
    Object newInstance(@Type(clazz = BlockPosProxy.class) Object pos, @Type(clazz = SignTextSlotProxy.class) Object slot);
}
