package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.mojang.brigadier.Message;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.plugin.command.BrigadierCommandCompiler;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import net.momirealms.craftengine.core.plugin.command.RawArgumentType;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Set;

// 适用于 1.20.6+ 的 Paper，COMMANDS 事件会在数据包重载后再次触发，因此每次都重新编译命令树
public final class PaperCommandRegistrar implements CommandRegistrar, Listener {
    private final JavaPlugin plugin;
    private final BukkitCommandManager manager;
    private final BrigadierCommandCompiler<CommandSourceStack, CommandSender> compiler;
    private final Set<String> labels = new HashSet<>();

    public PaperCommandRegistrar(JavaPlugin plugin, BukkitCommandManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        this.compiler = new BrigadierCommandCompiler<>(
                manager, CommandSourceStack::getSender, PaperArgumentType::new, component -> (Message) ComponentUtils.adventureToMinecraft(component), true
        );
    }

    @Override
    public void register(CommandTree<CommandSender> tree) {
        Bukkit.getPluginManager().registerEvents(this, this.plugin);
        this.plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            this.labels.clear();
            for (CommandTree.Node<CommandSender> root : tree.roots()) {
                this.labels.addAll(event.registrar().register(this.compiler.compile(root)));
            }
        });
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
            this.manager.handleSyntaxError(event.getSender(), input);
        }
    }

    private record PaperArgumentType(RawArgumentType type) implements CustomArgumentType<String, Object> {

        @NotNull
        @Override
        public String parse(@NotNull StringReader reader) throws CommandSyntaxException {
            return this.type.parse(reader);
        }

        @SuppressWarnings("unchecked")
        @NotNull
        @Override
        public ArgumentType<Object> getNativeType() {
            return (ArgumentType<Object>) this.type.clientType();
        }
    }
}
