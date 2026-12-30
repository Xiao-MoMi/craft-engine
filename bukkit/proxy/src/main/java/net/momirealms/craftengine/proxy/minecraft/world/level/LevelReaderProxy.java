package net.momirealms.craftengine.proxy.minecraft.world.level;

import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.levelgen.HeightmapProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.level.LevelReader")
public interface LevelReaderProxy extends BlockAndLightGetterProxy, CollisionGetterProxy, SignalGetterProxy {
    LevelReaderProxy INSTANCE = ASMProxyFactory.create(LevelReaderProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.level.LevelReader");

    @MethodInvoker(name = "dimensionType")
    Object dimensionType(Object target);

    @MethodInvoker(name = "getHeight")
    int getHeight(Object target, @Type(clazz = HeightmapProxy.TypesProxy.class) Object type, int x, int z);

    @MethodInvoker(name = "getBiome", activeIf = "min_version=26.4")
    Object getBiome(Object target, int x, int y, int z);

    @MethodInvoker(name = "getNoiseBiome", activeIf = "max_version=26.3")
    Object getNoiseBiome(Object target, int x, int y, int z);

    @MethodInvoker(name = "getBiome", activeIf = "max_version=26.3")
    Object getBiome(Object target, @Type(clazz = BlockPosProxy.class) Object pos);

    @MethodInvoker(name = "isEmptyBlock")
    boolean isEmptyBlock(Object target, @Type(clazz = BlockPosProxy.class) Object pos);

    @MethodInvoker(name = "getChunk")
    Object getChunk(Object target, int x, int z);

    @MethodInvoker(name = "getMaxLocalRawBrightness")
    int getMaxLocalRawBrightness(Object target, @Type(clazz = BlockPosProxy.class) Object blockPos);
}
