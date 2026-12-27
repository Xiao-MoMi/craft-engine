package net.momirealms.craftengine.core.plugin.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import org.jetbrains.annotations.Nullable;

import java.util.List;

// 只负责切分参数文本，真正的解析延迟到执行或补全时进行，这样所有解析错误都能使用插件自己的翻译
public final class RawArgumentType implements ArgumentType<String> {
    private final ArgumentParser<?> parser;
    private final List<CommandFlag<?>> excludedFlags;

    private RawArgumentType(@Nullable ArgumentParser<?> parser, List<CommandFlag<?>> excludedFlags) {
        this.parser = parser;
        this.excludedFlags = excludedFlags;
    }

    static RawArgumentType argument(CommandComponent<?> component, Command<?> command) {
        return new RawArgumentType(component.parser(), component.type() == CommandComponent.Type.OPTIONAL ? command.flags() : List.of());
    }

    static RawArgumentType flags() {
        return new RawArgumentType(null, List.of());
    }

    public ArgumentType<?> clientType() {
        return this.parser == null ? StringArgumentType.greedyString() : this.parser.clientType();
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        String input = reader.getString();
        int start = reader.getCursor();
        int end = this.parser == null ? input.length() : this.parser.findEnd(input, start);
        if (end == start || (this.parser == null && input.charAt(start) != '-') || CommandFlags.startsWithFlag(this.excludedFlags, input, start)) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader);
        }
        reader.setCursor(end);
        return input.substring(start, end);
    }
}
