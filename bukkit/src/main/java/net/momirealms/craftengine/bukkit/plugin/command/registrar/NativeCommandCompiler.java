package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.mojang.brigadier.Message;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.plugin.command.BrigadierCommandCompiler;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.DoubleArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.EntityArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.FloatArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.IdentifierArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.IntegerArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.ResourceLocationArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.StringArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.coordinates.Vec3ArgumentProxy;

class NativeCommandCompiler<S> extends BrigadierCommandCompiler<S> {

    NativeCommandCompiler(BukkitCommandManager manager) {
        super(manager, BukkitCommandSourceStack::fromNative, component -> (Message) ComponentUtils.adventureToMinecraft(component));
    }

    @Override
    protected ArgumentType<?> argumentType(ArgumentParser<?> parser) {
        if (parser == StringParser.GREEDY || parser == StringParser.GREEDY_FLAG_YIELDING) {
            return VersionHelper.isOrAbove26_4 ? StringArgumentProxy.INSTANCE.greedyString() : StringArgumentType.greedyString();
        }
        if (parser instanceof NumberParser<?> number) {
            return numberType(number);
        }
        if (parser == NamespacedKeyParser.INSTANCE) {
            if (!VersionHelper.isOrAbove1_21_11) {
                return ResourceLocationArgumentProxy.INSTANCE.id();
            }
            return VersionHelper.isOrAbove26_4 ? IdentifierArgumentProxy.INSTANCE.id$1() : IdentifierArgumentProxy.INSTANCE.id();
        }
        if (parser == SelectorParser.PLAYER) {
            return VersionHelper.isOrAbove26_4 ? EntityArgumentProxy.INSTANCE.player$1() : EntityArgumentProxy.INSTANCE.player();
        }
        if (parser == SelectorParser.PLAYERS) {
            return VersionHelper.isOrAbove26_4 ? EntityArgumentProxy.INSTANCE.players$1() : EntityArgumentProxy.INSTANCE.players();
        }
        if (parser == SelectorParser.ENTITIES) {
            return VersionHelper.isOrAbove26_4 ? EntityArgumentProxy.INSTANCE.entities$1() : EntityArgumentProxy.INSTANCE.entities();
        }
        if (parser == LocationParser.INSTANCE) {
            return VersionHelper.isOrAbove26_4 ? Vec3ArgumentProxy.INSTANCE.vec3$1(false) : Vec3ArgumentProxy.INSTANCE.vec3(false);
        }
        // 布尔值还允许 0 和 1，交给 BooleanParser 与枚举等单词参数一起校验。
        return VersionHelper.isOrAbove26_4 ? StringArgumentProxy.INSTANCE.word() : StringArgumentType.word();
    }

    private static ArgumentType<?> numberType(NumberParser<?> parser) {
        Number min = parser.min();
        Number max = parser.max();
        if (min instanceof Integer) {
            return VersionHelper.isOrAbove26_4 ? IntegerArgumentProxy.INSTANCE.integer(min.intValue(), max.intValue()) : IntegerArgumentType.integer(min.intValue(), max.intValue());
        }
        if (min instanceof Float) {
            return VersionHelper.isOrAbove26_4 ? FloatArgumentProxy.INSTANCE.floatArg(min.floatValue(), max.floatValue()) : FloatArgumentType.floatArg(min.floatValue(), max.floatValue());
        }
        return VersionHelper.isOrAbove26_4 ? DoubleArgumentProxy.INSTANCE.doubleArg(min.doubleValue(), max.doubleValue()) : DoubleArgumentType.doubleArg(min.doubleValue(), max.doubleValue());
    }
}
