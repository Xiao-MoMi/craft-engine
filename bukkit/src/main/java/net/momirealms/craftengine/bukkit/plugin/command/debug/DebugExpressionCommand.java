package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.context.PlayerOptionalContext;
import net.momirealms.craftengine.core.plugin.context.expression.Expressions;
import net.momirealms.craftengine.core.plugin.context.text.TextProviders;

public final class DebugExpressionCommand extends BukkitCommandFeature {

    public DebugExpressionCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .required("expression", StringParser.GREEDY)
                .handler(context -> {
                    CommandSourceStack source = context.source();
                    PlayerOptionalContext ctx = PlayerOptionalContext.of(source.player());
                    String resolved = TextProviders.fromString(context.<String>get("expression")).get(ctx).replace("\\<", "<"); // 与 ExpressionCondition 保持一致
                    source.sendMessage(DebugCommandOutput.title("Expression"));
                    source.sendMessage(DebugCommandOutput.value("Resolved input", resolved));
                    try {
                        double value = Expressions.evaluate(resolved);
                        source.sendMessage(DebugCommandOutput.value("Result", Double.toString(value)));
                    } catch (RuntimeException e) {
                        source.sendMessage(DebugCommandOutput.error("Invalid expression: " + String.valueOf(e.getMessage())));
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_expression";
    }
}
