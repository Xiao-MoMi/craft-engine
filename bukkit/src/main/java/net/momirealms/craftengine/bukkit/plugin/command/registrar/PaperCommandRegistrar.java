package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import net.momirealms.craftengine.proxy.mojang.brigadier.tree.CommandNodeProxy;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;

// 适用于 1.20.6+ 的 Paper，COMMANDS 事件会在数据包重载后再次触发，因此每次都重新编译命令树
public final class PaperCommandRegistrar implements CommandRegistrar, Listener {
    private final LifecycleEventManager<?> lifecycle;
    private final BukkitCommandManager manager;
    private volatile Registration registration;

    public PaperCommandRegistrar(BukkitCommandManager manager, LifecycleEventManager<?> lifecycle) {
        this.lifecycle = lifecycle;
        this.manager = manager;
    }

    @Override
    public void register() {
        this.lifecycle.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands registrar = event.registrar();
            RootCommandNode<CommandSourceStack> dispatcher = registrar.getDispatcher().getRoot();
            Map<String, CommandNode<CommandSourceStack>> labels = new HashMap<>();
            CommandTree tree = this.manager.commandTree();
            NativeCommandCompiler<CommandSourceStack> compiler = new NativeCommandCompiler<>(this.manager);
            for (CommandTree.Node root : tree.roots()) {
                // Paper 会为命名空间等标签创建新节点，记录注册后的实际对象，避免误删后来覆盖同名标签的命令。
                for (String label : registrar.register(compiler.compile(root))) {
                    CommandNode<CommandSourceStack> node = dispatcher.getChild(label);
                    if (node != null) {
                        labels.put(label, node);
                    }
                }
            }
            this.registration = new Registration(dispatcher, labels);
        });
    }

    @Override
    public void enable(JavaPlugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public void unregister() {
        HandlerList.unregisterAll(this);
        Registration current = this.registration;
        this.registration = null;
        if (current != null) {
            for (String label : current.labels.keySet()) {
                if (current.owns(label)) {
                    CommandNodeProxy.INSTANCE.removeCommand(current.root, label);
                }
            }
        }
    }

    // Brigadier 的语法错误默认使用原版提示，这里替换为插件自己的翻译
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOW)
    public void onUnknownCommand(UnknownCommandEvent event) {
        String input = event.getCommandLine();
        if (input.startsWith("/")) {
            input = input.substring(1);
        }
        int labelEnd = input.indexOf(' ');
        Registration current = this.registration;
        if (current == null || !current.owns(labelEnd == -1 ? input : input.substring(0, labelEnd))) {
            return;
        }
        BukkitCommandSourceStack source = BukkitCommandSourceStack.fromSender(event.getSender());
        if (source != null) {
            event.setMessage(null);
            this.manager.handleSyntaxError(source, input);
        }
    }

    private record Registration(RootCommandNode<CommandSourceStack> root, Map<String, CommandNode<CommandSourceStack>> labels) {

        private boolean owns(String label) {
            CommandNode<CommandSourceStack> node = this.labels.get(label);
            return node != null && this.root.getChild(label) == node;
        }
    }
}
