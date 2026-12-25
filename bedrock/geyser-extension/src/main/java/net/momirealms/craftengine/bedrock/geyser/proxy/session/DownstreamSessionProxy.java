package net.momirealms.craftengine.bedrock.geyser.proxy.session;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.geysermc.geyser.session.DownstreamSession;
import org.geysermc.mcprotocollib.network.Session;

@ReflectionProxy(name = "org.geysermc.geyser.session.DownstreamSession")
public interface DownstreamSessionProxy {
    DownstreamSessionProxy INSTANCE = ASMProxyFactory.create(DownstreamSessionProxy.class);

    @MethodInvoker(name = "getSession")
    Session session(DownstreamSession target);
}
