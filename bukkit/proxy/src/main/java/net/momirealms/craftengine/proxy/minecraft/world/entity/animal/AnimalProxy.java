package net.momirealms.craftengine.proxy.minecraft.world.entity.animal;

import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldSetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.world.entity.animal.Animal")
public interface AnimalProxy {
    AnimalProxy INSTANCE = ASMProxyFactory.create(AnimalProxy.class);
    Class<?> CLASS = SparrowClass.find("net.minecraft.world.entity.animal.Animal");

    @MethodInvoker(name = "isFood")
    boolean isFood(Object target, @Type(clazz = ItemStackProxy.class) Object stack);

    @MethodInvoker(name = "canFallInLove")
    boolean canFallInLove(Object target);

    @MethodInvoker(name = "canMate")
    boolean canMate(Object target, @Type(clazz = AnimalProxy.class) Object partner);

    @FieldSetter(name = "breedItem")
    void setBreedItem(Object target, Object stack);
}
