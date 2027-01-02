package net.momirealms.craftengine.bukkit.plugin.command.feature;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.momirealms.craftengine.bukkit.plugin.command.ResourceCommand;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.pack.PackEntry;
import net.momirealms.craftengine.core.pack.PackMeta;
import net.momirealms.craftengine.core.pack.PackRegistry;
import net.momirealms.craftengine.core.pack.PackRequirements;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.command.Command;
import net.momirealms.craftengine.core.plugin.command.CommandContext;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CraftEngineCommandManager;
import net.momirealms.craftengine.core.plugin.locale.MessageConstants;
import net.momirealms.craftengine.core.util.AdventureHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

public final class InfoResourceCommand extends ResourceCommand {
    public InfoResourceCommand(CraftEngineCommandManager commandManager, CraftEngine plugin) {
        super(commandManager, plugin);
    }

    @Override
    public Command.Builder assembleCommand(Command.Builder builder) {
        return this.packArgument(builder).handler(this::info);
    }

    private void info(CommandContext context) {
        PackRegistry registry = this.plugin().packManager().registry();
        String id = context.get("pack");
        PackEntry entry = registry.entry(id);
        if (entry == null || entry.pack() == null) {
            this.handleFailure(context, MessageConstants.COMMAND_RESOURCE_UNKNOWN, Component.text(id));
            return;
        }
        CommandSourceStack source = context.source();
        Pack pack = entry.pack();
        PackMeta meta = pack.meta();
        Component title = withVersion(Component.text(id), meta.version());
        List<Component> rows = new ArrayList<>();
        if (meta.description() != null && !meta.description().isBlank()) {
            rows.add(this.translated(source, "info.description", AdventureHelper.miniMessage().deserialize(meta.description())));
        }
        rows.add(this.translated(source, "info.status", this.status(source, entry)));
        if (meta.author() != null && !meta.author().isBlank()) {
            rows.add(this.translated(source, "info.author", Component.text(meta.author())));
        }
        if (!pack.namespace().isBlank()) {
            rows.add(this.translated(source, "info.namespace", Component.text(pack.namespace())));
        }
        rows.add(this.translated(source, "info.source", this.origin(source, entry)));
        rows.add(this.translated(source, "info.path", this.path(entry.path())));
        if (!pack.dependencies().isEmpty()) {
            rows.add(this.translated(source, "info.dependencies", this.links(source, pack.dependencies(), meta.requirements().dependencyVersions())));
        }
        if (!meta.softDependencies().isEmpty()) {
            rows.add(this.translated(source, "info.optional", this.links(source, meta.softDependencies())));
        }
        List<String> dependents = registry.dependents(id);
        if (!dependents.isEmpty()) {
            Component tree = this.link(source, "tree_resource", id, this.translated(source, "info.tree"));
            rows.add(this.translated(source, "info.dependents", this.links(source, dependents), tree));
        }
        if (!meta.loadAfter().isEmpty()) {
            rows.add(this.translated(source, "info.after", this.links(source, meta.loadAfter())));
        }
        if (!meta.loadBefore().isEmpty()) {
            rows.add(this.translated(source, "info.before", this.links(source, meta.loadBefore())));
        }
        String requirements = requirements(meta.requirements());
        if (!requirements.isEmpty()) {
            rows.add(this.translated(source, "info.requirements", Component.text(requirements)));
        }
        if (pack.rootCount() > 1) {
            StringJoiner subpacks = new StringJoiner(", ");
            for (int index = 1; index < pack.rootCount(); index++) {
                subpacks.add(pack.root(index).folder().getFileName().toString());
            }
            rows.add(this.translated(source, "info.subpacks", Component.text(subpacks.toString())));
        }
        if (!pack.disabledSubpacks().isEmpty()) {
            rows.add(this.translated(source, "info.disabled_subpacks", Component.text(String.join(", ", pack.disabledSubpacks()))));
        }
        this.handleFeedback(context, MessageConstants.COMMAND_RESOURCE_INFO, title, Component.join(JoinConfiguration.newlines(), rows));
    }

    private static String requirements(PackRequirements requirements) {
        StringJoiner text = new StringJoiner(", ");
        if (requirements.minecraft() != null) {
            text.add("Minecraft " + requirements.minecraft());
        }
        requirements.plugins().forEach((name, version) -> text.add(version.equals("*") ? name : name + " " + version));
        return text.toString();
    }

    @Override
    public String getFeatureID() {
        return "info_resource";
    }
}
