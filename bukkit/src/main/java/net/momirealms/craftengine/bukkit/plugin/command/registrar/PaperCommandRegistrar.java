package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.google.common.collect.MapMaker;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.adventure.text.ComponentProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceStackProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandsProxy;
import net.momirealms.craftengine.proxy.minecraft.server.MinecraftServerProxy;
import net.momirealms.craftengine.proxy.mojang.brigadier.tree.CommandNodeProxy;
import net.momirealms.craftengine.proxy.paper.command.ApiMirrorRootNodeProxy;
import net.momirealms.craftengine.proxy.paper.event.command.UnknownCommandEventProxy;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collections;
import java.util.List;
import java.util.Set;

// 适用于 1.20.6+ 的 Paper，COMMANDS 事件会在数据包重载后再次触发，因此每次都重新编译命令树
public final class PaperCommandRegistrar implements CommandRegistrar, Listener {
    private final LifecycleEventManager<?> lifecycle;
    private final BukkitCommandManager manager;
    private final Set<CommandNode<?>> registered = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

    public PaperCommandRegistrar(BukkitCommandManager manager, LifecycleEventManager<?> lifecycle) {
        this.lifecycle = lifecycle;
        this.manager = manager;
    }

    @Override
    public void register() {
        this.lifecycle.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands registrar = event.registrar();
            RootCommandNode<Object> dispatcher = ApiMirrorRootNodeProxy.INSTANCE.getDispatcher(registrar.getDispatcher().getRoot()).getRoot();
            CommandTree tree = this.manager.commandTree();
            NativeCommandCompiler<CommandSourceStack> compiler = new NativeCommandCompiler<>(this.manager);
            for (CommandTree.Node root : tree.roots()) {
                String name = root.component().name();
                String fallback = BukkitCommandRegistrar.NAMESPACE + ":" + name;
                CommandNode<Object> previous = dispatcher.getChild(name);
                CommandNode<Object> namespaced = dispatcher.getChild(fallback);
                Set<String> labels = registrar.register(compiler.compile(root));
                if (previous != null && !this.registered.contains(previous)) {
                    this.manager.logLabelConflict(name, labels.toString());
                } else if (namespaced != null && !this.registered.contains(namespaced)) {
                    this.manager.logLabelConflict(fallback, labels.toString());
                }
                for (String label : labels) {
                    CommandNode<Object> node = dispatcher.getChild(label);
                    if (node != null) {
                        this.registered.add(node);
                    }
                }
            }
        });
    }

    @Override
    public void enable(JavaPlugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public void unregister() {
        HandlerList.unregisterAll(this);
        if (this.registered.isEmpty()) {
            return;
        }
        RootCommandNode<Object> root = this.activeRoot();
        for (CommandNode<Object> node : List.copyOf(root.getChildren())) {
            if (this.registered.contains(node)) {
                CommandNodeProxy.INSTANCE.removeCommand(root, node.getName());
            }
        }
        this.registered.clear();
    }

    private RootCommandNode<Object> activeRoot() {
        // Bootstrap 会先注册候选树。只有服务器当前使用的调度器能决定标签归属。
        MinecraftServerProxy server = MinecraftServerProxy.INSTANCE;
        Object commands = server.getCommands(server.getServer());
        CommandsProxy proxy = CommandsProxy.INSTANCE;
        return (VersionHelper.isOrAbove26_4 ? proxy.upstreamDispatcher(commands) : proxy.getDispatcher(commands)).getRoot();
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUnknownCommand(UnknownCommandEvent event) {
        UnknownCommandEventProxy proxy = UnknownCommandEventProxy.INSTANCE;
        Object original = proxy.message(event);
        if (original == null) {
            return;
        }
        String input = event.getCommandLine();
        if (input.startsWith("/")) {
            input = input.substring(1);
        }
        int labelEnd = input.indexOf(' ');
        CommandNode<Object> node = this.activeRoot().getChild(labelEnd == -1 ? input : input.substring(0, labelEnd));
        if (node == null || !this.registered.contains(node)) {
            return;
        }
        Object stack = VersionHelper.isOrAbove1_21_10 ? proxy.getCommandSource(event) : null;
        BukkitCommandSourceStack source = CommandSourceStackProxy.CLASS.isInstance(stack) ? BukkitCommandSourceStack.fromNative(stack) : BukkitCommandSourceStack.fromSender(event.getSender());
        if (source == null || CommandSourceStackProxy.INSTANCE.isSilent(source.minecraftSource())) {
            return;
        }
        this.manager.handleSyntaxError(source, input, (key, message) -> {
            Object usage = ComponentUtils.adventureToPaperAdventure(Component.newline().append(message));
            proxy.message(event, ComponentProxy.INSTANCE.append(original, usage));
        });
    }
}
