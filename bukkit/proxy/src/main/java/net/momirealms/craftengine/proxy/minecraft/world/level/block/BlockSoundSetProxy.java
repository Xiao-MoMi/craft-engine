package net.momirealms.craftengine.proxy.minecraft.world.level.block;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

import java.util.Optional;

@ReflectionProxy(name = "net.minecraft.world.level.block.sounds.BlockSoundSet", activeIf = "min_version=26.4")
public interface BlockSoundSetProxy {
    BlockSoundSetProxy INSTANCE = ASMProxyFactory.create(BlockSoundSetProxy.class);

    @ConstructorInvoker
    Object newInstance(float volume,
                       float pitch,
                       Optional<Object> breakSound,
                       Optional<Object> stepSound,
                       Optional<Object> placeSound,
                       Optional<Object> hitSound,
                       Optional<Object> fallSound);

    @FieldGetter(name = "EMPTY", isStatic = true)
    Object empty();

    @FieldGetter(name = "volume")
    float getVolume(Object target);

    @FieldGetter(name = "pitch")
    float getPitch(Object target);

    @FieldGetter(name = "breakSound")
    Optional<Object> getBreakSound(Object target);

    @FieldGetter(name = "stepSound")
    Optional<Object> getStepSound(Object target);

    @FieldGetter(name = "placeSound")
    Optional<Object> getPlaceSound(Object target);

    @FieldGetter(name = "hitSound")
    Optional<Object> getHitSound(Object target);

    @FieldGetter(name = "fallSound")
    Optional<Object> getFallSound(Object target);
}
