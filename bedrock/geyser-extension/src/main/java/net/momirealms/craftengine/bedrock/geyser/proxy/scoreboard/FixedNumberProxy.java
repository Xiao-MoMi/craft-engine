package net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "org.geysermc.mcprotocollib.protocol.data.game.chat.numbers.FixedFormat")
public interface FixedNumberProxy {
    FixedNumberProxy INSTANCE = ASMProxyFactory.create(FixedNumberProxy.class);

    @MethodInvoker(name = "getValue")
    Object value(Object packet);
}

