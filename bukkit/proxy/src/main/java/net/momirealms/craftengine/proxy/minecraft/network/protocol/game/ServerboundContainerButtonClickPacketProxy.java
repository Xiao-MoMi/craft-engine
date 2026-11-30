package net.momirealms.craftengine.proxy.minecraft.network.protocol.game;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket")
public interface ServerboundContainerButtonClickPacketProxy {
    ServerboundContainerButtonClickPacketProxy INSTANCE = ASMProxyFactory.create(ServerboundContainerButtonClickPacketProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket");

    @FieldGetter(name = "containerId")
    int getContainerId(Object packet);

    @FieldGetter(name = "buttonId")
    int getButtonId(Object packet);
}
