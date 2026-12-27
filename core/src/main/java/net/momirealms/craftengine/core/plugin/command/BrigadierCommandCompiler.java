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

    protected Predicate<S> suggestionRequirement(CommandTree.Node node) {
        return source -> this.manager.canSuggest(this.sourceMapper.apply(source), node);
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
            result = new PermissionLiteral<>(component.name(), executor, requirement, node.hasPlayerOnly() ? this.suggestionRequirement(node) : requirement);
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
        CommandContext.Failure failure;
        try {
            failure = this.manager.execute(command, this.createContext(command, source, context, context.getInput().length()));
        } catch (CommandParseException e) {
            failure = new CommandContext.Failure(this.manager.invalidArgument(source, e));
        } catch (RuntimeException e) {
            failure = new CommandContext.Failure(this.manager.unexpectedError(source, command, e));
        }
        if (failure == null) {
            return com.mojang.brigadier.Command.SINGLE_SUCCESS;
        }
        Component error = failure.message();
        // 直接调用时省略空白错误，重定向时保留 execute store 的失败回调。
        if (error == null && !redirected(context)) {
            return 0;
        }
        throw new SimpleCommandExceptionType(this.tooltipMapper.apply(error == null ? Component.empty() : error)).create();
    }

    private static boolean redirected(com.mojang.brigadier.context.CommandContext<?> context) {
        // Paper 短命令可重定向到带命名空间的根节点，仍视为直接调用。
        int start = context.getRange().getStart();
        return start > 1 && (!(context.getRootNode() instanceof LiteralCommandNode<?>) || start != context.getInput().indexOf(' ') + 1);
    }

    private CommandContext createContext(Command command, CommandSourceStack source, com.mojang.brigadier.context.CommandContext<S> context, int end) throws CommandSyntaxException {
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
            if (name.equals(CommandFlags.ARGUMENT_NAME) || range.isEmpty() || input.charAt(start) == ' ') {
                StringReader reader = new StringReader(input.substring(0, end));
                reader.setCursor(start);
                this.readTail(command, result, reader, false);
                break;
            }
            CommandComponent component = command.argument(name);
            if (!command.flags().isEmpty()) {
                if (isFlag(command, component, input, start)) {
                    if (component.type() != CommandComponent.Type.OPTIONAL) {
                        throw invalidSyntax(command);
                    }
                    result.setFlagInput(input.substring(start, end));
                    break;
                }
                if (component.parser() == StringParser.GREEDY_FLAG_YIELDING) {
                    readText(command, result, name, input, range);
                    break;
                }
            }
            result.put(name, range, last.getArgument(name, Object.class));
        }
        return result;
    }

    private static boolean isFlag(Command command, CommandComponent component, String input, int start) {
        boolean yielding = component.parser() == StringParser.GREEDY_FLAG_YIELDING;
        return (yielding || component.type() == CommandComponent.Type.OPTIONAL)
                && CommandFlags.startsWithFlag(command.flags(), input, start)
                && !(yielding && CommandFlags.isTextBoundary(input, start));
    }

    // 贪婪标志分支或零宽参数抢占位置参数时，从首个未解析参数恢复。补全保留光标所在的最后一项。
    @Nullable
    private CommandComponent readTail(Command command, CommandContext context, StringReader reader, boolean suggesting) throws CommandSyntaxException {
        reader.skipWhitespace();
        for (CommandComponent component : command.components()) {
            if (component.isLiteral() || context.contains(component.name())) {
                continue;
            }
            if (!reader.canRead()) {
                if (!suggesting && component.type() == CommandComponent.Type.REQUIRED) {
                    throw invalidSyntax(command);
                }
                return component;
            }
            int start = reader.getCursor();
            String input = reader.getString();
            if (isFlag(command, component, input, start)) {
                if (component.type() == CommandComponent.Type.REQUIRED) {
                    throw invalidSyntax(command);
                }
                break;
            }
            ArgumentParser<?> parser = component.parser();
            if (parser == StringParser.GREEDY_FLAG_YIELDING || parser == StringParser.GREEDY) {
                if (!suggesting) {
                    readText(command, context, component.name(), input, StringRange.between(start, input.length()));
                }
                return component;
            }
            Object value;
            try {
                if (parser == StringParser.QUOTED && !StringReader.isQuotedStringStart(reader.peek())) {
                    // string() 无法读取不带引号的中文作者名。
                    reader.setCursor(ArgumentParser.tokenEnd(input, start));
                    value = input.substring(start, reader.getCursor());
                } else {
                    value = this.parseForSuggestions(parser, reader, context.source());
                }
            } catch (CommandSyntaxException e) {
                if (!suggesting) {
                    throw e;
                }
                reader.setCursor(start);
                return component;
            }
            int end = reader.getCursor();
            if (reader.canRead() && reader.peek() != ' ') {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherExpectedArgumentSeparator().createWithContext(reader);
            }
            if (end == start) {
                throw invalidSyntax(command);
            }
            if (suggesting && !reader.canRead()) {
                reader.setCursor(start);
                return component;
            }
            context.put(component.name(), StringRange.between(start, end), value);
            reader.skipWhitespace();
        }
        if (!suggesting && reader.canRead()) {
            if (!CommandFlags.startsWithFlag(command.flags(), reader.getString(), reader.getCursor())) {
                throw invalidSyntax(command);
            }
            context.setFlagInput(reader.getRemaining());
        }
        return null;
    }

    private static void readText(Command command, CommandContext result, String name, String input, StringRange range) {
        if (command.flags().isEmpty()) {
            result.put(name, range, range.get(input));
            return;
        }
        int start = range.getStart();
        int flags = CommandFlags.isTextBoundary(input, start) ? start : CommandFlags.findAfterText(command.flags(), input, start);
        if (flags >= 0 && flags < range.getEnd()) {
            int stop = flags;
            while (stop > start && input.charAt(stop - 1) == ' ') {
                stop--;
            }
            if (CommandFlags.isTextBoundary(input, flags)) {
                int text = CommandFlags.skipSpaces(input, flags + 2);
                String prefix = input.substring(start, stop);
                String suffix = input.substring(text, range.getEnd());
                if (prefix.isEmpty() && suffix.isEmpty()) {
                    throw invalidSyntax(command);
                }
                String value = prefix.isEmpty() || suffix.isEmpty() ? prefix + suffix : prefix + " " + suffix;
                result.put(name, range, value);
                return;
            }
            result.setFlagInput(input.substring(flags, range.getEnd()));
            range = StringRange.between(start, stop);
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
                if (!this.manager.canUse(source, command) || (command.playerOnly() && source.player() == null && !redirected(context.getLastChild()))) {
                    return Suggestions.empty();
                }
                CommandContext commandContext = this.createContext(command, source, context, builder.getStart());
                CommandComponent component = argument;
                if (!command.flags().isEmpty() && commandContext.flagInput() == null && builder.getRemaining().contains(" ")
                        && (component == null || component.type() == CommandComponent.Type.OPTIONAL)) {
                    StringReader reader = new StringReader(builder.getInput());
                    reader.setCursor(builder.getStart());
                    component = this.readTail(command, commandContext, reader, true);
                    if (reader.getCursor() != builder.getStart()) {
                        builder = builder.createOffset(reader.getCursor());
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
                if (component == null) {
                    return builder.buildFuture();
                }
                CompletableFuture<Suggestions> result = this.finishSuggestions(component.parser(), context, builder);
                if (result.isDone() && !result.isCompletedExceptionally()) {
                    return result;
                }
                return result.exceptionallyCompose(error -> {
                    this.manager.logSuggestionError(command, error);
                    return Suggestions.empty();
                });
            } catch (CommandParseException | CommandSyntaxException ignored) {
                return Suggestions.empty();
            } catch (RuntimeException e) {
                this.manager.logSuggestionError(command, e);
                return Suggestions.empty();
            }
        };
    }

    private void suggestFlags(SuggestionsBuilder builder, Command command, @Nullable CommandComponent component, CommandContext context) {
        String input = builder.getRemaining();
        String previous = context.flagInput();
        if (previous != null) {
            input = previous + input;
        } else if (component != null) {
            boolean optional = component.type() == CommandComponent.Type.OPTIONAL;
            if (component.parser() == StringParser.GREEDY_FLAG_YIELDING && input.contains(" ")) {
                if (CommandFlags.isTextBoundary(input, 0)) {
                    return;
                }
                if (!optional || !CommandFlags.startsWithFlag(command.flags(), input, 0)) {
                    int start = CommandFlags.findAfterText(command.flags(), input, 0);
                    if (start >= 0 && start + 2 < input.length() && CommandFlags.isTextBoundary(input, start)) {
                        return;
                    }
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
        private final Predicate<S> suggestionRequirement;

        private PermissionLiteral(String name, @Nullable com.mojang.brigadier.Command<S> command, Predicate<S> requirement, Predicate<S> suggestionRequirement) {
            super(
                    name,
                    command,
                    requirement,
                    null,
                    null,
                    false
            );
            this.suggestionRequirement = suggestionRequirement;
        }

        @Override
        public CompletableFuture<Suggestions> listSuggestions(com.mojang.brigadier.context.CommandContext<S> context, SuggestionsBuilder builder) {
            boolean allowed = redirected(context.getLastChild()) ? this.canUse(context.getSource()) : this.suggestionRequirement.test(context.getSource());
            return allowed ? super.listSuggestions(context, builder) : Suggestions.empty();
        }
    }
}
