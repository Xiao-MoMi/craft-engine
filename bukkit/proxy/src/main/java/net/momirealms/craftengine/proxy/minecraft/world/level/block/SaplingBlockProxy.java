package net.momirealms.craftengine.proxy.minecraft.world.level.block;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldSetter;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.TreeType;

@ReflectionProxy(name = "net.minecraft.world.level.block.SaplingBlock")
public interface SaplingBlockProxy {
    SaplingBlockProxy INSTANCE = ASMProxyFactory.create(SaplingBlockProxy.class);

    @FieldSetter(name = "treeType", isStatic = true, activeIf = "!has_patch=folia")
    void setTreeType(TreeType type);

    @MethodInvoker(name = "setTreeTypeRT", isStatic = true, activeIf = "has_patch=leaf && !has_patch=folia", optional = true)
    default void setLeafTreeType(TreeType type) {
        this.setTreeType(type);
    }

    @FieldGetter(name = "treeTypeRT", isStatic = true, activeIf = "has_patch=folia")
    ThreadLocal<TreeType> getRegionTreeType();
}
