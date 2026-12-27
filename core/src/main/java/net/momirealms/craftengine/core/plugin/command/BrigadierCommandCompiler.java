package net.momirealms.craftengine.core.plugin.command;

import com.mojang.brigadier.Message;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;

public abstract class BrigadierCommandCompiler<S> {
    private final AbstractCommandManager manager;
    private final Function<S, CommandSourceStack> sourceMapper;
    private final Function<Component, Message> tooltipMapper;

    protected BrigadierCommandCompiler(AbstractCommandManager manager, Function<S, CommandSourceStack> sourceMapper, Function<Component, Message> tooltipMapper) {
        this.manager = manager;
        this.sourceMapper = sourceMapper;
        this.tooltipMapper = tooltipMapper;
    }

    protected abstract ArgumentType<?> argumentType(ArgumentParser<?> parser);

    protected Object parseForSuggestions(ArgumentParser<?> parser, StringReader reader, CommandSourceStack source) throws CommandSyntaxException {
        return this.argumentType(parser).parse(reader);
    }

    protected boolean useNativeSuggestions(ArgumentParser<?> parser) {
        return false;
    }

    protected CompletableFuture<Suggestions> finishSuggestions(ArgumentParser<?> parser, com.mojang.brigadier.context.CommandContext<S> context, SuggestionsBuilder builder) {
        return builder.buildFuture();
    }

    protected boolean isQuoted(ArgumentParser<?> parser) {
        return parser == StringParser.QUOTED;
    }

    protected Predicate<S> requirement(CommandTree.Node node) {
        return source -> this.manager.canAccess(this.sourceMapper.apply(source), node);
    }

    protected SuggestionProvider<S> wrapSuggestions(SuggestionProvider<S> provider) {
        return provider;
    }

    public LiteralCommandNode<S> compile(CommandTree.Node root) {
        return (LiteralCommandNode<S>) this.compileNode(root);
    }

    private CommandNode<S> compileNode(CommandTree.Node node) {
        CommandComponent component = node.component();
        Command command = node.command();
        Predicate<S> requirement = this.requirement(node);
        com.mojang.brigadier.Command<S> executor = command == null ? null : context -> this.execute(command, context);
        CommandNode<S> result;
        if (component.isLiteral()) {
            result = new PermissionLiteral<>(component.name(), executor, requirement);
        } else {
            RequiredArgumentBuilder<S, ?> argument = RequiredArgumentBuilder.argument(component.name(), this.argumentType(component.parser()));
            if (this.hasSuggestions(component)) {
                argument.suggests(this.wrapSuggestions(this.suggestions(component, node.owner())));
            }
            result = argument.requires(requirement).executes(executor).build();
        }
        boolean suggestsFlags = false;
        for (CommandTree.Node child : node.children()) {
            CommandComponent next = child.component();
            if (next.type() == CommandComponent.Type.OPTIONAL && this.hasSuggestions(next)) {
                suggestsFlags = true;
            }
            result.addChild(this.compileNode(child));
        }
        if (command != null && !command.flags().isEmpty() && component.parser() != StringParser.GREEDY_FLAG_YIELDING && component.parser() != StringParser.GREEDY) {
            RequiredArgumentBuilder<S, ?> flags = RequiredArgumentBuilder.argument(CommandFlags.ARGUMENT_NAME, this.argumentType(StringParser.GREEDY));
            // 同层可选参数已经提供标志时，只向服务端请求一次补全。
            if (!suggestsFlags) {
                flags.suggests(this.wrapSuggestions(this.suggestions(null, command)));
            }
            result.addChild(flags.requires(requirement).executes(executor).build());
        }
        return result;
    }

    private boolean hasSuggestions(CommandComponent component) {
        return component.suggestions() != null || !this.useNativeSuggestions(component.parser());
    }

    private int execute(Command command, com.mojang.brigadier.context.CommandContext<S> context) throws CommandSyntaxException {
        CommandSourceStack source = this.sourceMapper.apply(context.getSource());
        Component error;
        try {
            error = this.manager.execute(command, this.createContext(command, source, context, context.getInput().length()));
        } catch (CommandParseException e) {
            error = this.manager.invalidArgument(source, e);
        } catch (RuntimeException e) {
            error = this.manager.unexpectedError(source, command, e);
        }
        if (error == null) {
            return com.mojang.brigadier.Command.SINGLE_SUCCESS;
        }
        if (error == Component.empty()) {
            // Paper 的短命令可能重定向到带命名空间的根节点。仅直接调用时省略空白错误，保留 execute store 的失败回调。
            int start = context.getRange().getStart();
            if (start <= 1 || (context.getRootNode() instanceof LiteralCommandNode<?> && start == context.getInput().indexOf(' ') + 1)) {
                return 0;
            }
        }
        throw new SimpleCommandExceptionType(this.tooltipMapper.apply(error)).create();
    }

    private CommandContext createContext(Command command, CommandSourceStack source, com.mojang.brigadier.context.CommandContext<S> context, int end) {
        String input = context.getInput();
        CommandContext result = new CommandContext(source, command, input);
        // 旧版补全回调会传入最外层上下文。参数取最后一次重定向后的节点，执行栈仍取当前回调。
        com.mojang.brigadier.context.CommandContext<S> last = context.getLastChild();
        for (ParsedCommandNode<S> parsed : last.getNodes()) {
            StringRange range = parsed.getRange();
            if (!(parsed.getNode() instanceof ArgumentCommandNode<?, ?>) || range.getEnd() > end) {
                continue;
            }
            String name = parsed.getNode().getName();
            int start = range.getStart();
            if (name.equals(CommandFlags.ARGUMENT_NAME)) {
                this.readFlags(command, result, input, start, end);
                break;
            }
            CommandComponent component = command.argument(name);
            if (!command.flags().isEmpty()) {
                boolean flag = CommandFlags.startsWithFlag(command.flags(), input, start);
                if (component.type() == CommandComponent.Type.OPTIONAL && flag) {
                    result.setFlagInput(input.substring(start, end));
                    break;
                }
                if (component.parser() == StringParser.GREEDY_FLAG_YIELDING) {
                    if (flag) {
                        throw invalidSyntax(command);
                    }
                    readText(command, result, name, input, range);
                    break;
                }
            }
            result.put(name, range, last.getArgument(name, Object.class));
        }
        return result;
    }

    private void readFlags(Command command, CommandContext result, String input, int start, int end) {
        if (!CommandFlags.startsWithFlag(command.flags(), input, start)) {
            // 原生 string() 无法读取未加引号的中文作者名。仅兼容纯文本尾部，不重新解析选择器、数字或坐标。
            for (CommandComponent component : command.components()) {
                if (component.type() != CommandComponent.Type.OPTIONAL || result.contains(component.name())) {
                    continue;
                }
                if (component.parser() == StringParser.GREEDY_FLAG_YIELDING) {
                    readText(command, result, component.name(), input, StringRange.between(start, end));
                    return;
                }
                if (component.parser() != StringParser.QUOTED || input.charAt(start) == '"' || input.charAt(start) == '\'') {
                    throw invalidSyntax(command);
                }
                int stop = ArgumentParser.tokenEnd(input, start);
                result.put(component.name(), StringRange.between(start, stop), input.substring(start, stop));
                start = stop + 1;
                if (start >= end) {
                    return;
                }
                if (CommandFlags.startsWithFlag(command.flags(), input, start)) {
                    break;
                }
            }
        }
        if (!CommandFlags.startsWithFlag(command.flags(), input, start)) {
            throw invalidSyntax(command);
        }
        result.setFlagInput(input.substring(start, end));
    }

    private static void readText(Command command, CommandContext result, String name, String input, StringRange range) {
        int flags = CommandFlags.findAfterText(command.flags(), input, range.getStart());
        if (flags >= 0 && flags < range.getEnd()) {
            result.setFlagInput(input.substring(flags, range.getEnd()));
            range = StringRange.between(range.getStart(), flags - 1);
        }
        result.put(name, range, range.get(input));
    }

    private static CommandParseException invalidSyntax(Command command) {
        return new CommandParseException("exception.invalid_syntax", Component.text("/" + command.syntax()));
    }

    private SuggestionProvider<S> suggestions(@Nullable CommandComponent argument, Command command) {
        return (context, builder) -> {
            try {
                CommandSourceStack source = this.sourceMapper.apply(context.getSource());
                if (!this.manager.canUse(source, command) || (command.playerOnly() && source.player() == null)) {
                    return Suggestions.empty();
                }
                CommandContext commandContext = this.createContext(command, source, context, builder.getStart());
                CommandComponent component = argument;
                if (!command.flags().isEmpty() && commandContext.flagInput() == null && builder.getRemaining().endsWith(" ")
                        && (component == null || component.type() == CommandComponent.Type.OPTIONAL)) {
                    // 贪婪标志节点会抢占带尾随空格的可选参数。只恢复被抢占的部分，保留前面已解析的原生值。
                    List<CommandComponent> components = command.components();
                    for (int i = 0; i < components.size(); i++) {
                        CommandComponent optional = components.get(i);
                        if (optional.type() != CommandComponent.Type.OPTIONAL || commandContext.contains(optional.name())) {
                            continue;
                        }
                        if (builder.getRemaining().isEmpty() || CommandFlags.startsWithFlag(command.flags(), builder.getInput(), builder.getStart())) {
                            break;
                        }
                        int end = this.readOptional(commandContext, optional, builder.getInput(), builder.getStart());
                        if (end == builder.getStart()) {
                            break;
                        }
                        builder = builder.createOffset(end + 1);
                        component = i + 1 < components.size() ? components.get(i + 1) : null;
                    }
                }
                String input = builder.getRemaining();
                if (component != null && commandContext.flagInput() == null) {
                    Collection<Suggestion> suggestions = component.suggestions() == null
                            ? component.parser().suggest(commandContext, input)
                            : component.suggestions().suggest(commandContext, input);
                    this.addSuggestions(builder, suggestions, this.isQuoted(component.parser()));
                }
                if (!command.flags().isEmpty()) {
                    this.suggestFlags(builder, command, component, commandContext);
                }
                return component == null ? builder.buildFuture() : this.finishSuggestions(component.parser(), context, builder);
            } catch (CommandParseException ignored) {
                return Suggestions.empty();
            } catch (RuntimeException e) {
                this.manager.logSuggestionError(command, e);
                return Suggestions.empty();
            }
        };
    }

    private int readOptional(CommandContext context, CommandComponent component, String input, int start) {
        ArgumentParser<?> parser = component.parser();
        if (parser == StringParser.GREEDY_FLAG_YIELDING || parser == StringParser.GREEDY) {
            return start;
        }
        StringReader reader = new StringReader(input);
        reader.setCursor(start);
        Object value;
        if (parser == StringParser.QUOTED && !StringReader.isQuotedStringStart(reader.peek())) {
            reader.setCursor(ArgumentParser.tokenEnd(input, start));
            value = input.substring(start, reader.getCursor());
        } else {
            try {
                value = this.parseForSuggestions(parser, reader, context.source());
            } catch (CommandSyntaxException ignored) {
                return start;
            }
        }
        int end = reader.getCursor();
        if (end == start || !reader.canRead() || reader.peek() != ' ') {
            return start;
        }
        context.put(component.name(), StringRange.between(start, end), value);
        return end;
    }

    private void suggestFlags(SuggestionsBuilder builder, Command command, @Nullable CommandComponent component, CommandContext context) {
        String input = builder.getRemaining();
        String previous = context.flagInput();
        if (previous != null) {
            input = previous + input;
        } else if (component != null) {
            boolean optional = component.type() == CommandComponent.Type.OPTIONAL;
            if (component.parser() == StringParser.GREEDY_FLAG_YIELDING && input.contains(" ")) {
                if (!optional || !CommandFlags.startsWithFlag(command.flags(), input, 0)) {
                    int start = CommandFlags.findAfterText(command.flags(), input, 0);
                    input = input.substring(start < 0 ? input.lastIndexOf(' ') + 1 : start);
                }
            } else if (!optional || (input.contains(" ") && !input.startsWith("-"))) {
                return;
            }
        }
        int offset = builder.getInput().lastIndexOf(' ') + 1;
        SuggestionsBuilder token = offset == builder.getStart() ? builder : builder.createOffset(offset);
        this.addSuggestions(token, CommandFlags.suggest(command.flags(), context, input), false);
        if (token != builder) {
            builder.add(token);
        }
    }

    private void addSuggestions(SuggestionsBuilder builder, Collection<Suggestion> suggestions, boolean quoted) {
        String remaining = builder.getRemaining();
        if (quoted && (remaining.startsWith("\"") || remaining.startsWith("'"))) {
            remaining = remaining.substring(1);
        }
        for (Suggestion suggestion : suggestions) {
            if (!StringUtils.containsIgnoreCase(suggestion.text(), remaining)) {
                continue;
            }
            String text = quoted ? StringArgumentType.escapeIfRequired(suggestion.text()) : suggestion.text();
            if (suggestion.tooltip() == null) {
                builder.suggest(text);
            } else {
                builder.suggest(text, this.tooltipMapper.apply(suggestion.tooltip()));
            }
        }
    }

    private static final class PermissionLiteral<S> extends LiteralCommandNode<S> {

        private PermissionLiteral(String name, @Nullable com.mojang.brigadier.Command<S> command, Predicate<S> requirement) {
            super(
                    name,
                    command,
                    requirement,
                    null,
                    null,
                    false
            );
        }

        @Override
        public CompletableFuture<Suggestions> listSuggestions(com.mojang.brigadier.context.CommandContext<S> context, SuggestionsBuilder builder) {
            return this.canUse(context.getSource()) ? super.listSuggestions(context, builder) : Suggestions.empty();
        }
    }
}
