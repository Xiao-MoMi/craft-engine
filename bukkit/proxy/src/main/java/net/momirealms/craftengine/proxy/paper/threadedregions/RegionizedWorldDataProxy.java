package net.momirealms.craftengine.proxy.paper.threadedregions;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldSetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.Map;

@ReflectionProxy(name = "io.papermc.paper.threadedregions.RegionizedWorldData", activeIf = "has_patch=folia")
public interface RegionizedWorldDataProxy {
    RegionizedWorldDataProxy INSTANCE = ASMProxyFactory.create(RegionizedWorldDataProxy.class);

    @FieldGetter(name = "captureTreeGeneration")
    boolean isCapturingTreeGeneration(Object target);

    @FieldSetter(name = "captureTreeGeneration")
    void setCaptureTreeGeneration(Object target, boolean capture);

    @FieldGetter(name = "capturedBlockStates")
    Map<Object, Object> getCapturedBlockStates(Object target);
}
