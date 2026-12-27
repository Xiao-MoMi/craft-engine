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
import net.momirealms.craftengine.core.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public final class BrigadierCommandCompiler<S, C> {
    private final AbstractCommandManager<C> manager;
    private final Function<S, C> senderMapper;
    private final Function<RawArgumentType, ArgumentType<String>> argumentTypeMapper;
    private final Function<Component, Message> tooltipMapper;
    private final boolean clientSuggestions;

    public BrigadierCommandCompiler(
            AbstractCommandManager<C> manager,
            Function<S, C> senderMapper,
            Function<RawArgumentType, ArgumentType<String>> argumentTypeMapper,
            Function<Component, Message> tooltipMapper,
            boolean clientSuggestions
    ) {
        this.manager = manager;
        this.senderMapper = senderMapper;
        this.argumentTypeMapper = argumentTypeMapper;
        this.tooltipMapper = tooltipMapper;
        this.clientSuggestions = clientSuggestions;
    }

    public LiteralCommandNode<S> compile(CommandTree.Node<C> root) {
        return (LiteralCommandNode<S>) this.compileNode(root).build();
    }

    private ArgumentBuilder<S, ?> compileNode(CommandTree.Node<C> node) {
        CommandComponent<C> component = node.component();
        Command<C> command = node.command();
        ArgumentBuilder<S, ?> builder;
        if (component.isLiteral()) {
            builder = LiteralArgumentBuilder.literal(component.name());
        } else {
            builder = RequiredArgumentBuilder
                    .<S, String>argument(component.name(), this.argumentTypeMapper.apply(RawArgumentType.argument(component, node.owner())))
                    .suggests(this.suggestions(component, node.owner()));
        }
        builder.requires(source -> this.manager.canAccess(this.senderMapper.apply(source), node));
        for (CommandTree.Node<C> child : node.children()) {
            builder.then(this.compileNode(child));
        }
        if (command != null) {
            builder.executes(context -> this.execute(command, context));
            if (!command.flags().isEmpty()) {
                builder.then(RequiredArgumentBuilder
                        .<S, String>argument(CommandFlags.ARGUMENT_NAME, this.argumentTypeMapper.apply(RawArgumentType.flags()))
                        .suggests(this.flagSuggestions(command))
                        .executes(context -> this.execute(command, context)));
            }
        }
        return builder;
    }

    private int execute(Command<C> command, com.mojang.brigadier.context.CommandContext<S> context) {
        this.manager.execute(command, this.createContext(command, context));
        return com.mojang.brigadier.Command.SINGLE_SUCCESS;
    }

    private CommandContext<C> createContext(Command<C> command, com.mojang.brigadier.context.CommandContext<S> context) {
        String input = context.getInput();
        Map<String, String> arguments = new HashMap<>();
        for (ParsedCommandNode<S> parsed : context.getNodes()) {
            // 补全时输入会被截断到光标处，忽略超出范围的节点
            if (parsed.getNode() instanceof ArgumentCommandNode<?, ?> && parsed.getRange().getEnd() <= input.length()) {
                arguments.put(parsed.getNode().getName(), parsed.getRange().get(input));
            }
        }
        return new CommandContext<>(this.senderMapper.apply(context.getSource()), command, arguments);
    }

    @Nullable
    private SuggestionProvider<S> suggestions(CommandComponent<C> component, Command<C> command) {
        if (component.suggestions() == null && this.clientSuggestions && component.parser().hasClientSuggestions()) {
            return null;
        }
        return (context, builder) -> {
            CommandContext<C> commandContext = this.createContext(command, context);
            if (!command.senderType().isInstance(commandContext.sender())) {
                return builder.buildFuture();
            }
            String input = builder.getRemaining();
            Collection<Suggestion> suggestions;
            try {
                suggestions = component.suggestions() == null
                        ? component.parser().suggest(commandContext, input)
                        : component.suggestions().suggest(commandContext, input);
            } catch (CommandParseException e) {
                return builder.buildFuture();
            }
            this.addSuggestions(builder, suggestions);
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<S> flagSuggestions(Command<C> command) {
        return (context, builder) -> {
            String input = builder.getRemaining();
            SuggestionsBuilder tokenBuilder = builder.createOffset(builder.getStart() + input.lastIndexOf(' ') + 1);
            this.addSuggestions(tokenBuilder, CommandFlags.suggest(command.flags(), this.createContext(command, context), input));
            return tokenBuilder.buildFuture();
        };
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
