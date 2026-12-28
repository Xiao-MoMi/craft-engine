package net.momirealms.craftengine.proxy.minecraft.world.level.block.entity;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;

@ReflectionProxy(name = "net.minecraft.world.level.block.entity.SignTextSlot", activeIf = "min_version=26.3")
public interface SignTextSlotProxy {
    SignTextSlotProxy INSTANCE = ASMProxyFactory.create(SignTextSlotProxy.class);

    @FieldGetter(name = "FRONT", isStatic = true)
    Object getFront();

    @FieldGetter(name = "BACK", isStatic = true)
    Object getBack();
}
