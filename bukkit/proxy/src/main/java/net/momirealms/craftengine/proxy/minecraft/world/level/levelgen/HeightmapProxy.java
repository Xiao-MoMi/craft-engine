package net.momirealms.craftengine.proxy.minecraft.world.level.levelgen;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.level.levelgen.Heightmap")
public interface HeightmapProxy {

    @ReflectionProxy(name = "net.minecraft.world.level.levelgen.Heightmap$Types")
    interface TypesProxy {
        TypesProxy INSTANCE = ASMProxyFactory.create(TypesProxy.class);
        Object MOTION_BLOCKING = INSTANCE.getMotionBlocking();

        @FieldGetter(name = "MOTION_BLOCKING", isStatic = true)
        Object getMotionBlocking();
    }
}
