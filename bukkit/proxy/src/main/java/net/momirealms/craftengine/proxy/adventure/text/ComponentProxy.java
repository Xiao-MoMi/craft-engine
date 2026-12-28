package net.momirealms.craftengine.proxy.adventure.text;

import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.List;

@ReflectionProxy(name = "net{}kyori{}adventure{}text{}Component", ignoreRelocation = true, activeIf = "has_patch=paper")
public interface ComponentProxy {
    ComponentProxy INSTANCE = ASMProxyFactory.create(ComponentProxy.class);
    Class<?> CLASS = SparrowClass.find("net{}kyori{}adventure{}text{}Component".replace("{}", "."));

    @MethodInvoker(name = "append")
    Object append(Object target, @Type(clazz = ComponentProxy.class) Object child);

    @MethodInvoker(name = "children")
    List<Object> children(Object target);
}
