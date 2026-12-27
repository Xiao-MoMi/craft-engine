package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;

// 适用于 1.20.6+ 的 Paper，COMMANDS 事件会在数据包重载后再次触发，因此每次都重新编译命令树
public final class PaperCommandRegistrar implements CommandRegistrar, Listener {
    private final LifecycleEventManager<?> lifecycle;
    private final BukkitCommandManager manager;
    private final Set<String> labels = new HashSet<>();

    public PaperCommandRegistrar(BukkitCommandManager manager, LifecycleEventManager<?> lifecycle) {
        this.lifecycle = lifecycle;
        this.manager = manager;
    }

    @Override
    public void register() {
        this.lifecycle.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            this.labels.clear();
            CommandTree tree = this.manager.commandTree();
            NativeCommandCompiler<CommandSourceStack> compiler = new NativeCommandCompiler<>(this.manager);
            for (CommandTree.Node root : tree.roots()) {
                this.labels.addAll(event.registrar().register(compiler.compile(root)));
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
        this.labels.clear();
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
        if (this.labels.contains(labelEnd == -1 ? input : input.substring(0, labelEnd))) {
            event.setMessage(null);
            this.manager.handleSyntaxError(BukkitCommandSourceStack.fromSender(event.getSender()), input);
        }
    }
}
