package net.momirealms.craftengine.proxy.adventure.audience;

import net.momirealms.craftengine.proxy.adventure.text.ComponentProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net{}kyori{}adventure{}audience{}Audience", ignoreRelocation = true, activeIf = "has_patch=paper")
public interface AudienceProxy {
    AudienceProxy INSTANCE = ASMProxyFactory.create(AudienceProxy.class);

    @MethodInvoker(name = "sendMessage")
    void sendMessage(Object target, @Type(clazz = ComponentProxy.class) Object message);
}
