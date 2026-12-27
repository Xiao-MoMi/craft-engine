package net.momirealms.craftengine.core.plugin.command;

import com.mojang.brigadier.Message;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.command.parser.ArgumentParser;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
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

    protected Predicate<S> requirement(CommandTree.Node node) {
        return source -> this.manager.canAccess(this.sourceMapper.apply(source), node);
    }

    protected SuggestionProvider<S> wrapSuggestions(SuggestionProvider<S> provider) {
        return provider;
    }

    public LiteralCommandNode<S> compile(CommandTree.Node root) {
        return (LiteralCommandNode<S>) this.compileNode(root).build();
    }

    private ArgumentBuilder<S, ?> compileNode(CommandTree.Node node) {
        CommandComponent component = node.component();
        Command command = node.command();
        ArgumentBuilder<S, ?> builder = component.isLiteral()
                ? LiteralArgumentBuilder.literal(component.name())
                : this.argument(component.name(), this.argumentType(component.parser()), this.suggestions(component, node.owner()));
        builder.requires(this.requirement(node));
        boolean hasOptional = false;
        for (CommandTree.Node child : node.children()) {
            hasOptional |= child.component().type() == CommandComponent.Type.OPTIONAL;
            builder.then(this.compileNode(child));
        }
        if (command != null) {
            builder.executes(context -> this.execute(command, context));
            if (!command.flags().isEmpty() && component.parser() != StringParser.GREEDY_FLAG_YIELDING && component.parser() != StringParser.GREEDY) {
                // 同层的可选参数统一提供参数和标志补全，避免客户端向服务端重复请求。
                SuggestionProvider<S> suggestions = hasOptional ? null : this.suggestions(null, command);
                builder.then(this.argument(CommandFlags.ARGUMENT_NAME, this.argumentType(StringParser.GREEDY), suggestions)
                        .executes(context -> this.execute(command, context)));
            }
        }
        return builder;
    }

    private <T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type, @Nullable SuggestionProvider<S> suggestions) {
        RequiredArgumentBuilder<S, T> builder = RequiredArgumentBuilder.argument(name, type);
        if (suggestions != null) {
            builder.suggests(this.wrapSuggestions(suggestions));
        }
        return builder;
    }

    private int execute(Command command, com.mojang.brigadier.context.CommandContext<S> context) {
        this.manager.execute(command, this.createContext(command, context, context.getInput().length()));
        return com.mojang.brigadier.Command.SINGLE_SUCCESS;
    }

    private CommandContext createContext(Command command, com.mojang.brigadier.context.CommandContext<S> context, int end) {
        String input = context.getInput();
        Map<String, String> arguments = new HashMap<>();
        // 旧版 Brigadier 补全时传入最外层上下文，只读取最后一次重定向后的参数。
        for (ParsedCommandNode<S> parsed : context.getLastChild().getNodes()) {
            if (!(parsed.getNode() instanceof ArgumentCommandNode<?, ?>) || parsed.getRange().getEnd() > end) {
                continue;
            }
            String name = parsed.getNode().getName();
            int start = parsed.getRange().getStart();
            if (name.equals(CommandFlags.ARGUMENT_NAME)) {
                this.readTail(command, arguments, input.substring(start, end));
                break;
            }
            if (!command.flags().isEmpty()) {
                CommandComponent component = command.argument(name);
                // word 可以读入 --silent，贪婪字符串也会消费后续标志。只在这些边界重新切分。
                if (component.type() == CommandComponent.Type.OPTIONAL && CommandFlags.startsWithFlag(command.flags(), input, start)) {
                    arguments.put(CommandFlags.ARGUMENT_NAME, input.substring(start, end));
                    break;
                }
                if (component.parser() == StringParser.GREEDY_FLAG_YIELDING) {
                    int flags = CommandFlags.findAfterText(command.flags(), input, start);
                    if (flags >= 0 && flags < end) {
                        arguments.put(name, input.substring(start, flags - 1));
                        arguments.put(CommandFlags.ARGUMENT_NAME, input.substring(flags, end));
                        break;
                    }
                }
            }
            arguments.put(name, parsed.getRange().get(input));
        }
        return new CommandContext(this.sourceMapper.apply(context.getSource()), command, arguments);
    }

    private void readTail(Command command, Map<String, String> arguments, String tail) {
        // 原生可选参数校验失败时 Brigadier 可能选中同层贪婪标志节点，保留原参数的错误翻译。
        int start = 0;
        for (CommandComponent component : command.components()) {
            if (component.type() != CommandComponent.Type.OPTIONAL || arguments.containsKey(component.name())) {
                continue;
            }
            if (CommandFlags.startsWithFlag(command.flags(), tail, start)) {
                break;
            }
            int end = component.parser().findEnd(tail, start);
            arguments.put(component.name(), tail.substring(start, end));
            start = end + 1;
            if (start >= tail.length()) {
                return;
            }
        }
        arguments.put(CommandFlags.ARGUMENT_NAME, tail.substring(start));
    }

    private SuggestionProvider<S> suggestions(@Nullable CommandComponent component, Command command) {
        return (context, builder) -> {
            CommandContext commandContext = this.createContext(command, context, builder.getStart());
            if (command.playerOnly() && commandContext.source().player() == null) {
                return builder.buildFuture();
            }
            String input = builder.getRemaining();
            if (component != null && commandContext.flagInput() == null) {
                try {
                    Collection<Suggestion> suggestions = component.suggestions() == null
                            ? component.parser().suggest(commandContext, input)
                            : component.suggestions().suggest(commandContext, input);
                    this.addSuggestions(builder, suggestions);
                } catch (CommandParseException ignored) {
                }
            }
            if (!command.flags().isEmpty()) {
                this.suggestFlags(builder, command, component, commandContext);
            }
            return builder.buildFuture();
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
        this.addSuggestions(token, CommandFlags.suggest(command.flags(), context, input));
        if (token != builder) {
            builder.add(token);
        }
    }

    private void addSuggestions(SuggestionsBuilder builder, Collection<Suggestion> suggestions) {
        String remaining = builder.getRemaining();
        for (Suggestion suggestion : suggestions) {
            if (!StringUtils.containsIgnoreCase(suggestion.text(), remaining)) {
                continue;
            }
            if (suggestion.tooltip() == null) {
                builder.suggest(suggestion.text());
            } else {
                builder.suggest(suggestion.text(), this.tooltipMapper.apply(suggestion.tooltip()));
            }
        }
    }
}
