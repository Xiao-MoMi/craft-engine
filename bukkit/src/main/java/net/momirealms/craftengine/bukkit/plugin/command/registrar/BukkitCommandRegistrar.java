package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.core.plugin.command.BrigadierCommandCompiler;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftServerProxy;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// 适用于没有 Brigadier 注册 API 的服务端，通过 CommandMap 转发到独立的 dispatcher
public final class BukkitCommandRegistrar implements CommandRegistrar {
    private static final String NAMESPACE = "craftengine";
    private final BukkitCommandManager manager;
    private final CommandDispatcher<CommandSender> dispatcher = new CommandDispatcher<>();
    private final BrigadierCommandCompiler<CommandSender, CommandSender> compiler;
    private final CommandMap commandMap;
    private final List<Command> commands = new ArrayList<>();

    public BukkitCommandRegistrar(BukkitCommandManager manager) {
        this.manager = manager;
        this.commandMap = (CommandMap) CraftServerProxy.INSTANCE.getCommandMap(Bukkit.getServer());
        this.compiler = new BrigadierCommandCompiler<>(
                manager, sender -> sender, type -> type, component -> new LiteralMessage(""), false
        );
    }

    @Override
    public void register(CommandTree<CommandSender> tree) {
        for (CommandTree.Node<CommandSender> root : tree.roots()) {
            this.dispatcher.getRoot().addChild(this.compiler.compile(root));
            ForwardingCommand command = new ForwardingCommand(root);
            this.commandMap.register(NAMESPACE, command);
            this.commands.add(command);
        }
    }

    @Override
    public void unregister() {
        for (Command command : this.commands) {
            command.unregister(this.commandMap);
        }
        this.commands.clear();
    }

    private final class ForwardingCommand extends Command {
        private final CommandTree.Node<CommandSender> root;

        private ForwardingCommand(CommandTree.Node<CommandSender> root) {
            super(root.component().name());
            this.root = root;
        }

        @Override
        public boolean execute(@NotNull CommandSender sender, @NotNull String label, @NotNull String @NotNull [] args) {
            String input = this.input(args).stripTrailing();
            try {
                BukkitCommandRegistrar.this.dispatcher.execute(input, sender);
            } catch (CommandSyntaxException e) {
                BukkitCommandRegistrar.this.manager.handleSyntaxError(sender, input);
            }
            return true;
        }

        // Bukkit 只会替换最后一个空格之后的文本，因此需要裁掉补全结果中已经输入的部分
        @NotNull
        @Override
        public List<String> tabComplete(@NotNull CommandSender sender, @NotNull String alias, @NotNull String @NotNull [] args) {
            String input = this.input(args);
            int offset = input.lastIndexOf(' ') + 1;
            List<String> completions = new ArrayList<>();
            for (Suggestion suggestion : BukkitCommandRegistrar.this.dispatcher
                    .getCompletionSuggestions(BukkitCommandRegistrar.this.dispatcher.parse(input, sender)).join().getList()) {
                String applied = suggestion.apply(input);
                if (applied.toLowerCase(Locale.ROOT).startsWith(input.substring(0, offset).toLowerCase(Locale.ROOT))) {
                    completions.add(applied.substring(offset));
                }
            }
            return completions;
        }

        @Override
        public boolean testPermissionSilent(@NotNull CommandSender target) {
            return BukkitCommandRegistrar.this.manager.canAccess(target, this.root);
        }

        private String input(String[] args) {
            return args.length == 0 ? this.getName() : this.getName() + " " + String.join(" ", args);
        }
    }
}
