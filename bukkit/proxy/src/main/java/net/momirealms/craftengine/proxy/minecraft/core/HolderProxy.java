package net.momirealms.craftengine.proxy.minecraft.core;

import net.momirealms.craftengine.proxy.minecraft.core.component.DataComponentMapProxy;
import net.momirealms.craftengine.proxy.minecraft.resources.IdentifierProxy;
import net.momirealms.craftengine.proxy.minecraft.resources.ResourceKeyProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.*;

import java.util.Collection;
import java.util.Set;

@ReflectionProxy(name = "net.minecraft.core.Holder")
public interface HolderProxy {
    HolderProxy INSTANCE = ASMProxyFactory.create(HolderProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.core.Holder");

    @MethodInvoker(name = "value")
    Object value(Object target);

    @MethodInvoker(name = "isBound")
    boolean isBound(Object target);

    @MethodInvoker(name = "is")
    boolean is$0(Object target, @Type(clazz = IdentifierProxy.class) Object identifier);

    @MethodInvoker(name = "is")
    boolean is$1(Object target, @Type(clazz = ResourceKeyProxy.class) Object resourceKey);

    @MethodInvoker(name = "getRegisteredName", activeIf = "min_version=1.20.5")
    String getRegisteredName(Object target);

    @MethodInvoker(name = "direct", isStatic = true)
    Object direct(Object value);

    @ReflectionProxy(name = "net.minecraft.core.Holder$Direct")
    interface DirectProxy extends HolderProxy {
        DirectProxy INSTANCE = ASMProxyFactory.create(DirectProxy.class);
    }

    @ReflectionProxy(name = "net.minecraft.core.Holder$Reference")
    interface ReferenceProxy extends HolderProxy {
        ReferenceProxy INSTANCE = ASMProxyFactory.create(ReferenceProxy.class);
        Class<?> CLASS = SparrowClass.find("net.minecraft.core.Holder$Reference");

        @FieldGetter(name = "tags", activeIf = "max_version=26.3")
        Set<Object> getTags(Object target);

        @MethodInvoker(name = "boundTags", activeIf = "min_version=26.4")
        Set<Object> boundTags(Object target);

        @FieldSetter(name = "tags", activeIf = "max_version=26.3")
        void setTags(Object target, Set<?> tags);

        @MethodInvoker(name = "bindTags", activeIf = "min_version=26.4")
        void bindTags(Object target, Collection<?> tags);

        @MethodInvoker(name = "bindValue")
        void bindValue(Object target, Object value);

        @MethodInvoker(name = "bindComponents", activeIf = "min_version=26.1")
        void bindComponents(Object target, @Type(clazz = DataComponentMapProxy.class) Object components);

        @FieldGetter(name = "key")
        Object getKey(Object target);
    }
}
