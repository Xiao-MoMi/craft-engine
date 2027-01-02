package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandFeature;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.AdventureHelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class ListResourceCommand extends BukkitCommandFeature {

    public ListResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return builder
                .handler(context -> {
                    Collection<Pack> packs = this.plugin().packManager().loadedPacks();
                    List<Pack> enabled = new ArrayList<>();
                    List<Pack> disabled = new ArrayList<>();
                    for (Pack pack : packs) {
                        if (pack.enabled()) {
                            enabled.add(pack);
                        } else {
                            disabled.add(pack);
                        }
                    }
                    this.handleFeedback(
                            context,
                            MessageConstants.COMMAND_RESOURCE_LIST,
                            Component.text(enabled.size()),
                            Component.empty().children(this.getChildComponents(enabled)),
                            Component.text(disabled.size()),
                            Component.empty().children(this.getChildComponents(disabled))
                    );
                });
    }

    private List<Component> getChildComponents(List<Pack> packs) {
        List<Component> components = new ArrayList<>();
        for (int i = 0; i < packs.size(); i++) {
            Pack pack = packs.get(i);
            components.add(this.getPackComponent(pack));
            if (i != packs.size() - 1) {
                components.add(Component.text(", "));
            }
        }
        if (components.isEmpty()) {
            return List.of(Component.text("[]"));
        }
        return components;
    }

    private Component getPackComponent(Pack pack) {
        String description = pack.meta().description();
        String version = pack.meta().version();
        String author = pack.meta().author();
        String text = version == null ? pack.id() : pack.id() + " v" + version;
        Component base = Component.text("[" + text + "]");
        if (author != null || description != null) {
            if (author != null && description != null) {
                base = base.hoverEvent(HoverEvent.showText(Component.empty().children(List.of(Component.text("by: " + author).color(NamedTextColor.YELLOW), Component.newline(), AdventureHelper.miniMessage().deserialize(description)))));
            } else if (author != null) {
                base = base.hoverEvent(HoverEvent.showText(Component.text("by: " + author)));
            } else {
                base = base.hoverEvent(HoverEvent.showText(AdventureHelper.miniMessage().deserialize(description)));
            }
        }
        if (pack.blockedReason() != null) {
            base = base.append(Component.text(" (" + pack.blockedReason() + ")", NamedTextColor.YELLOW));
        }
        return base;
    }

    @Override
    public String getFeatureID() {
        return "list_resource";
    }
}
