package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.mojang.brigadier.Message;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.bukkit.plugin.command.parser.LocationParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.NamespacedKeyParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.SelectorParser;
import net.momirealms.craftengine.bukkit.plugin.command.parser.WorldParser;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.plugin.command.BrigadierCommandCompiler;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.plugin.command.parser.NumberParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceStackProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.ParseContextProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.ServerPlayerSuggestionContextProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.DoubleArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.EntityArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.FloatArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.IdentifierArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.IntegerArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.ResourceLocationArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.StringArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.coordinates.Vec3ArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.paper.command.CommandSourceStackSuggestionContextProxy;

import java.util.List;
import java.util.concurrent.CompletableFuture;

class NativeCommandCompiler<S> extends BrigadierCommandCompiler<S> {

    NativeCommandCompiler(BukkitCommandManager manager) {
        super(manager, BukkitCommandSourceStack::fromNative, component -> (Message) ComponentUtils.adventureToMinecraft(component));
    }

    @Override
    protected Object parseForSuggestions(ArgumentParser<?> parser, StringReader reader, CommandSourceStack source) throws CommandSyntaxException {
        if (parser instanceof SelectorParser<?> && VersionHelper.isOrAbove1_21) {
            Object stack = source.minecraftSource();
            return this.argumentType(parser).parse(reader, VersionHelper.isOrAbove26_4 ? ParseContextProxy.INSTANCE.of(stack) : stack);
        }
        return super.parseForSuggestions(parser, reader, source);
    }

    @Override
    protected boolean useNativeSuggestions(ArgumentParser<?> parser) {
        return parser == LocationParser.INSTANCE;
    }

    @Override
    protected boolean isQuoted(ArgumentParser<?> parser) {
        return parser == WorldParser.INSTANCE || super.isQuoted(parser);
    }

    @SuppressWarnings("unchecked")
    @Override
    protected CompletableFuture<Suggestions> finishSuggestions(ArgumentParser<?> parser, CommandContext<S> context, SuggestionsBuilder builder) {
        String input = builder.getRemaining();
        if (!(parser instanceof SelectorParser<?>) || (!input.isEmpty() && !input.startsWith("@"))) {
            return builder.buildFuture();
        }
        if (VersionHelper.isOrAbove26_4) {
            // 26.4 的原生选择器只接受补全上下文，不能直接传入执行栈。
            Object stack = context.getSource();
            if (VersionHelper.hasPaperPatch) {
                context = context.copyFor((S) CommandSourceStackSuggestionContextProxy.INSTANCE.from(CommandSourceStackProxy.INSTANCE.getBukkitSender(stack), stack));
            } else {
                Object player = CommandSourceStackProxy.INSTANCE.getEntity(stack);
                if (!ServerPlayerProxy.CLASS.isInstance(player)) {
                    return builder.buildFuture();
                }
                context = context.copyFor((S) ServerPlayerSuggestionContextProxy.INSTANCE.newInstance(player));
            }
        }
        return this.argumentType(parser).listSuggestions(context, builder.restart())
                .thenApply(result -> mergeSelectorSuggestions(builder, result, parser == SelectorParser.PLAYER));
    }

    static Suggestions mergeSelectorSuggestions(SuggestionsBuilder builder, Suggestions result, boolean singlePlayer) {
        // 空输入只合并原生选择器，玩家名必须经过可见性过滤。
        String input = builder.getRemaining();
        boolean single = singlePlayer && !input.contains("[");
        if (input.isEmpty() || single) {
            result = Suggestions.create(builder.getInput(), result.getList().stream()
                    .filter(entry -> !input.isEmpty() || entry.getText().startsWith("@"))
                    .filter(entry -> !single || (!entry.getText().equals("@a") && !entry.getText().equals("@e")))
                    .toList());
        }
        Suggestions existing = builder.build();
        return existing.isEmpty() ? result : Suggestions.merge(builder.getInput(), List.of(existing, result));
    }

    @Override
    protected ArgumentType<?> argumentType(ArgumentParser<?> parser) {
        if (this.isQuoted(parser)) {
            return VersionHelper.isOrAbove26_4 ? StringArgumentProxy.INSTANCE.string() : StringArgumentType.string();
        }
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
