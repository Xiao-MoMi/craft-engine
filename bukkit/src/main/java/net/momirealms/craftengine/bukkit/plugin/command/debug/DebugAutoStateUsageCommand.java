package net.momirealms.craftengine.bukkit.plugin.command.debug;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.block.AutoStateGroup;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.pack.allocator.BlockStateCandidate;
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

public final class DebugAutoStateUsageCommand extends BukkitCommandFeature<CommandSender> {

    public DebugAutoStateUsageCommand(CraftEngineCommandManager<CommandSender> commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder<? extends CommandSender> assembleCommand(Command.Builder<CommandSender> builder) {
        return builder
                .required("id", StringParser.GREEDY_FLAG_YIELDING, (context, input) -> {
                    if (plugin().isReloading()) {
                        return List.of();
                    }
                    List<String> suggestions = new ArrayList<>();
                    VisualBlockStateAllocator allocator = plugin().blockManager().visualBlockStateAllocator();
                    for (AutoStateGroup stateGroup : allocator.groups()) {
                        if (!allocator.candidates(stateGroup).isEmpty()) {
                            suggestions.addAll(stateGroup.ids());
                        }
                    }
                    return suggestions.stream().map(Suggestion::suggestion).toList();
                })
                .handler(context -> {
                    if (this.plugin().isReloading()) {
                        context.sender().sendMessage("The plugin is reloading. Please wait until the process is complete.");
                        return;
                    }
                    String group = context.get("id");
                    BukkitBlockManager blockManager = plugin().blockManager();
                    VisualBlockStateAllocator allocator = blockManager.visualBlockStateAllocator();
                    AutoStateGroup stateGroup = allocator.groupById(group);
                    Sender sender = plugin().senderFactory().wrap(context.sender());
                    if (stateGroup == null) {
                        sender.sendMessage(DebugCommandOutput.error("Unknown auto-state group '" + group + "'"));
                        return;
                    }
                    List<BlockStateCandidate> candidates = allocator.candidates(stateGroup);
                    if (candidates.isEmpty()) {
                        sender.sendMessage(DebugCommandOutput.warning("Auto-state group '" + group + "' has no candidates"));
                        return;
                    }
                    int i = 0;
                    sender.sendMessage(DebugCommandOutput.title("Auto State Usage"));
                    sender.sendMessage(DebugCommandOutput.value("Group", stateGroup.id()));
                    sender.sendMessage(DebugCommandOutput.value("Candidates", candidates.size()));
                    sender.sendMessage(DebugCommandOutput.stateLegend());
                    Map<String, BlockStateWrapper> cachedStates = allocator.cachedBlockStates();
                    Map<BlockStateWrapper, String> reversed = new HashMap<>(cachedStates.size());
                    for (Map.Entry<String, BlockStateWrapper> entry : cachedStates.entrySet()) {
                        reversed.put(entry.getValue(), entry.getKey());
                    }
                    List<Component> batch = new ArrayList<>();
                    for (BlockStateCandidate candidate : candidates) {
                        BlockStateWrapper appearance = candidate.blockState();
                        Key baseBlockId = appearance.ownerId();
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
        return "debug_auto_state_usage";
    }
}
