package net.momirealms.craftengine.bukkit.util;

import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JavaOps;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.nbt.NbtOpsProxy;
import net.momirealms.craftengine.proxy.minecraft.resources.RegistryOpsProxy;
import net.momirealms.sparrow.nbt.Tag;
import net.momirealms.sparrow.nbt.codec.*;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;

public final class RegistryOps {
    private RegistryOps() {}

    private static <T> DynamicOps<T> create(DynamicOps<T> ops) {
        Object access = RegistryUtils.getRegistryAccess();
        return VersionHelper.isOrAbove26_4 ? RegistryOpsProxy.INSTANCE.create$1(ops, access) : RegistryOpsProxy.INSTANCE.create(ops, access);
    }

    public static final DynamicOps<Object> NBT = create(NbtOpsProxy.NBT_OPS_INSTANCE);
    public static final DynamicOps<Tag> SPARROW_NBT = create(VersionHelper.isOrAbove1_20_5 ? NBTOps.INSTANCE : LegacyNBTOps.INSTANCE);
    public static final DynamicOps<Object> JAVA = create(SparrowClass.existsNoRemap("com.mojang.serialization.JavaOps") ? JavaOps.INSTANCE : LegacyJavaOps.INSTANCE);
    public static final DynamicOps<JsonElement> JSON = create(VersionHelper.isOrAbove1_20_5 ? JsonOps.INSTANCE : LegacyJsonOps.INSTANCE);
}
