package net.momirealms.craftengine.proxy.minecraft.server.permissions;

import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.Nullable;

@ReflectionProxy(name = "net.minecraft.server.permissions.PermissionSetSupplier", activeIf = "min_version=26.4 && !has_patch=paper")
public interface PermissionSetSupplierProxy {
    PermissionSetSupplierProxy INSTANCE = ASMProxyFactory.create(PermissionSetSupplierProxy.class);

    @Nullable
    @MethodInvoker(name = "getBukkitSender")
    CommandSender getBukkitSender(Object target);
}
