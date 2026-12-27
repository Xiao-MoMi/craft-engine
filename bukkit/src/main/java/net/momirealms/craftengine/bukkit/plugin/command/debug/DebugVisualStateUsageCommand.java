package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.pack.allocator.VisualBlockStateAllocator;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.command.parser.StringParser;
import net.momirealms.craftengine.core.plugin.command.sender.Sender;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DebugVisualStateUsageCommand extends BukkitCommandFeature<CommandSender> {

    public DebugVisualStateUsageCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(Command.Builder<CommandSender> builder) {
        return builder
                .required("id", StringParser.GREEDY_FLAG_YIELDING, (context, input) -> plugin().blockManager().blockStateArranger().keySet().stream().map(it -> Suggestion.suggestion(it.toString())).toList())
                .handler(context -> {
                    String data = context.get("id");
                    BukkitBlockManager blockManager = plugin().blockManager();
                    Key baseBlockId = Key.of(data);
                    List<BlockStateWrapper> appearances = blockManager.blockStateArranger().get(baseBlockId);
                    Sender sender = plugin().senderFactory().wrap(context.sender());
                    if (appearances == null) {
                        sender.sendMessage(DebugCommandOutput.error("Unknown visual-state group '" + baseBlockId + "'"));
                        return;
                    }
                    int i = 0;
                    sender.sendMessage(DebugCommandOutput.title("Visual State Usage"));
                    sender.sendMessage(DebugCommandOutput.value("Base block", baseBlockId));
                    sender.sendMessage(DebugCommandOutput.value("Appearances", appearances.size()));
                    sender.sendMessage(DebugCommandOutput.stateLegend());
                    VisualBlockStateAllocator allocator = blockManager.visualBlockStateAllocator();
                    Map<String, BlockStateWrapper> cachedStates = allocator.cachedBlockStates();
                    Map<BlockStateWrapper, String> reversed = new HashMap<>(cachedStates.size());
                    for (Map.Entry<String, BlockStateWrapper> entry : cachedStates.entrySet()) {
                        reversed.put(entry.getValue(), entry.getKey());
                    }
                    List<Component> batch = new ArrayList<>();
                    for (BlockStateWrapper appearance : appearances) {
                        Component text = Component.text("|");
                        List<Integer> reals = blockManager.appearanceToRealStates(appearance.registryId());
                        if (reals.isEmpty()) {
                            String cached = reversed.get(appearance);
                            if (cached != null) {
                                Component hover = Component.text("[Inactive] " + baseBlockId.value() + ":" + i).color(NamedTextColor.GRAY);
                                hover = hover.append(Component.newline()).append(Component.text(cached).color(NamedTextColor.GRAY));
                                text = text.color(NamedTextColor.GRAY).hoverEvent(HoverEvent.showText(hover));
                            } else {
                                Component hover = Component.text("[Available] " + baseBlockId.value() + ":" + i).color(NamedTextColor.GREEN);
                                hover = hover.append(Component.newline()).append(Component.text(appearance.getAsString()).color(NamedTextColor.GREEN));
                                text = text.color(NamedTextColor.GREEN).hoverEvent(HoverEvent.showText(hover));
                            }
                        } else {
                            boolean forced = allocator.isForcedState(appearance);
                            NamedTextColor stateColor = forced ? NamedTextColor.RED : NamedTextColor.YELLOW;
                            Component hover = Component.text((forced ? "[Forced] " : "[Auto] ") + baseBlockId.value() + ":" + i).color(stateColor);
                            List<Component> hoverChildren = new ArrayList<>();
                            hoverChildren.add(Component.newline());
                            hoverChildren.add(Component.text(appearance.getAsString()).color(stateColor));
                            for (int real : reals) {
                                hoverChildren.add(Component.newline());
                                hoverChildren.add(Component.text(blockManager.getImmutableBlockStateUnsafe(real).toString()).color(NamedTextColor.GRAY));
                            }
                            text = text.color(stateColor).hoverEvent(HoverEvent.showText(hover.children(hoverChildren)));
                        }
                        batch.add(text);
                        i++;
                        if (batch.size() == 100) {
                            sender.sendMessage(Component.text("  ").children(batch));
                            batch.clear();
                        }
                    }
                    if (!batch.isEmpty()) {
                        sender.sendMessage(Component.text("  ").children(batch));
                        batch.clear();
                    }
                });
    }

    @Override
    public String getFeatureID() {
        return "debug_visual_state_usage";
    }
}
