package net.momirealms.craftengine.bukkit.plugin.command.registrar;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandManager;
import net.momirealms.craftengine.bukkit.plugin.command.BukkitCommandSourceStack;
import net.momirealms.craftengine.bukkit.util.ServerUtils;
import net.momirealms.craftengine.core.plugin.command.CommandTree;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftServerProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.command.BukkitCommandWrapperProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.command.CraftCommandMapProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.command.VanillaCommandWrapperProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandBoxProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandsProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.suggestions.SuggestionProvidersProxy;
import net.momirealms.craftengine.proxy.minecraft.server.MinecraftServerProxy;
import net.momirealms.craftengine.proxy.minecraft.server.permissions.PermissionSetSupplierProxy;
import net.momirealms.craftengine.proxy.mojang.brigadier.tree.CommandNodeProxy;
import net.momirealms.sparrow.reflection.clazz.SparrowClass;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public final class BukkitCommandRegistrar implements CommandRegistrar, Listener {
    private static final String NAMESPACE = "craftengine";
    private final BukkitCommandManager manager;
    private final CommandMap commandMap;
    private final Set<Command> commands = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<CommandNode<Object>, RootCommandNode<Object>> vanillaNodes = new IdentityHashMap<>();

    public BukkitCommandRegistrar(BukkitCommandManager manager) {
        this.manager = manager;
        this.commandMap = (CommandMap) CraftServerProxy.INSTANCE.getCommandMap(Bukkit.getServer());
    }

    @Override
    public void register() {
        CommandTree tree = this.manager.commandTree();
        NativeCommandCompiler<Object> compiler = VersionHelper.isOrAbove26_4 ? this.modernCompiler() : new NativeCommandCompiler<>(this.manager);
        Object commands = VersionHelper.isOrAbove26_4 ? null : CommandsProxy.INSTANCE.newInstance();
        CommandDispatcher<Object> nativeDispatcher = VersionHelper.isOrAbove26_4 ? new CommandDispatcher<>() : CommandsProxy.INSTANCE.getDispatcher(commands);
        for (CommandTree.Node root : tree.roots()) {
            nativeDispatcher.getRoot().addChild(compiler.compile(root));
        }
        if (VersionHelper.isOrAbove26_4) {
            // 26.4 在构造 Commands 时生成独立的解析树和补全树，必须先添加所有节点。
            commands = CommandsProxy.INSTANCE.newInstance(nativeDispatcher);
        }
        // CraftServer.syncCommands 会将 VanillaCommandWrapper 的节点直接装入服务器命令树。
        for (CommandNode<Object> node : nativeDispatcher.getRoot().getChildren()) {
            Command command = VanillaCommandWrapperProxy.INSTANCE.newInstance(commands, node);
            command.setPermission(null);
            this.commandMap.register(NAMESPACE, command);
            this.commands.add(command);
        }
    }

    @Override
    public void enable(JavaPlugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        // 原版 execute run 仍然重定向到启动时的命令树。等 CraftServer 分配完所有标签后再同步，避免生成额外的 minecraft: 别名。
        Object server = MinecraftServerProxy.INSTANCE.getServer();
        Object vanilla = MinecraftServerProxy.INSTANCE.getVanillaCommandDispatcher(server);
        Object current = MinecraftServerProxy.INSTANCE.getCommands(server);
        CommandsProxy proxy = CommandsProxy.INSTANCE;
        if (VersionHelper.isOrAbove26_4) {
            CommandBoxProxy box = CommandBoxProxy.INSTANCE;
            this.attachCommands(box.getDispatcher(proxy.parseBox(vanilla)), box.getDispatcher(proxy.parseBox(current)));
            this.attachCommands(box.getDispatcher(proxy.suggestionBox(vanilla)), box.getDispatcher(proxy.suggestionBox(current)));
        } else {
            this.attachCommands(proxy.getDispatcher(vanilla), proxy.getDispatcher(current));
        }
    }

    private void attachCommands(CommandDispatcher<Object> vanilla, CommandDispatcher<Object> current) {
        RootCommandNode<Object> target = vanilla.getRoot();
        for (Map.Entry<String, Command> entry : CraftCommandMapProxy.INSTANCE.getKnownCommands(this.commandMap).entrySet()) {
            if (!this.commands.contains(entry.getValue()) || target.getChild(entry.getKey()) != null) {
                continue;
            }
            CommandNode<Object> node = current.getRoot().getChild(entry.getKey());
            if (node != null) {
                target.addChild(node);
                this.vanillaNodes.put(node, target);
            }
        }
    }

    @Override
    public void unregister() {
        HandlerList.unregisterAll(this);
        if (this.commands.isEmpty()) {
            return;
        }
        this.vanillaNodes.forEach((node, root) -> {
            if (root.getChild(node.getName()) == node) {
                CommandNodeProxy.INSTANCE.removeCommand(root, node.getName());
            }
        });
        this.vanillaNodes.clear();
        CraftCommandMapProxy.INSTANCE.getKnownCommands(this.commandMap).values().removeIf(this.commands::contains);
        for (Command command : this.commands) {
            command.unregister(this.commandMap);
        }
        this.commands.clear();
        if (ServerUtils.isRunning()) {
            CraftServerProxy.INSTANCE.syncCommands(Bukkit.getServer());
        }
    }

    private NativeCommandCompiler<Object> modernCompiler() {
        // Spigot 26.4 只接受可转换到解析树和补全树的原生权限谓词及补全提供者。
        return new NativeCommandCompiler<>(this.manager) {
            @Override
            protected Predicate<Object> requirement(CommandTree.Node node) {
                return BukkitCommandWrapperProxy.INSTANCE.newInstance(Bukkit.getServer(), new PermissionCommand(node));
            }

            @Override
            protected SuggestionProvider<Object> wrapSuggestions(SuggestionProvider<Object> provider) {
                return ModernSuggestions.wrap((context, builder) -> {
                    CommandSender sender = PermissionSetSupplierProxy.INSTANCE.getBukkitSender(context.getSource());
                    if (sender == null) {
                        return Suggestions.empty();
                    }
                    return provider.getSuggestions(context.copyFor(VanillaCommandWrapperProxy.INSTANCE.getListener(sender)), builder);
                });
            }
        };
    }

    private final class PermissionCommand extends Command {
        private final CommandTree.Node node;

        private PermissionCommand(CommandTree.Node node) {
            super(node.component().name());
            this.node = node;
        }

        @Override
        public boolean testPermissionSilent(@NotNull CommandSender sender) {
            return BukkitCommandRegistrar.this.manager.canAccess(BukkitCommandSourceStack.fromSender(sender), this.node);
        }

        @Override
        public boolean execute(@NotNull CommandSender sender, @NotNull String label, @NotNull String @NotNull [] args) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class ModernSuggestions {
        private static final Class<?> TYPE = SparrowClass.find("net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion");
        private static final MethodHandle GET_SUGGESTIONS;

        static {
            try {
                MethodType type = MethodType.methodType(CompletableFuture.class, CommandContext.class, SuggestionsBuilder.class);
                MethodHandle method = MethodHandles.publicLookup().findVirtual(SuggestionProvider.class, "getSuggestions", type);
                GET_SUGGESTIONS = MethodHandles.dropArguments(method, 1, Object.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private static SuggestionProvider<Object> wrap(SuggestionProvider<Object> provider) {
            Object suggestion = MethodHandleProxies.asInterfaceInstance(TYPE, GET_SUGGESTIONS.bindTo(provider));
            return SuggestionProvidersProxy.INSTANCE.serverOnly(suggestion);
        }
    }
}
