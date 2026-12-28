package net.momirealms.craftengine.bukkit.plugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.entity.BukkitEntity;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.scheduler.impl.AbstractBukkitExecutor;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.plugin.command.CommandSourceStack;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.adventure.audience.AudienceProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.command.VanillaCommandWrapperProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.CommandSourceStackProxy;
import net.momirealms.craftengine.proxy.minecraft.commands.arguments.EntityAnchorArgumentProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec2Proxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.CommandMinecart;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public final class BukkitCommandSourceStack implements CommandSourceStack {
    private final Object handle;
    private final @Nullable CommandSender sender;
    private final @Nullable CommandSender caller;
    private final @Nullable Block senderBlock;

    private BukkitCommandSourceStack(Object handle, @Nullable CommandSender sender) {
        this.handle = handle;
        this.sender = sender;
        CommandSender caller = sender;
        while (caller instanceof ProxiedCommandSender proxy) {
            caller = proxy.getCaller();
        }
        this.caller = caller;
        // execute 可以改变执行位置，在异步回调前保留命令方块的实际位置。
        this.senderBlock = VersionHelper.hasFoliaPatch && caller instanceof BlockCommandSender block ? block.getBlock() : null;
    }

    public static BukkitCommandSourceStack fromNative(Object handle) {
        CommandSender sender;
        try {
            sender = CommandSourceStackProxy.INSTANCE.getBukkitSender(handle);
        } catch (UnsupportedOperationException e) {
            // 早期版本的空命令源及 debug function 的追踪器不提供 Bukkit 发送者。
            sender = null;
        }
        return new BukkitCommandSourceStack(handle, sender);
    }

    @Nullable
    public static BukkitCommandSourceStack fromSender(CommandSender sender) {
        Object handle = nativeSource(sender);
        return handle == null ? null : new BukkitCommandSourceStack(handle, sender);
    }

    @Nullable
    public static Object nativeSource(CommandSender sender) {
        try {
            return VanillaCommandWrapperProxy.INSTANCE.getListener(sender);
        } catch (IllegalArgumentException | ClassCastException | UnsupportedOperationException e) {
            return null;
        }
    }

    @Override
    public Object minecraftSource() {
        return this.handle;
    }

    @Nullable
    @Override
    public BukkitEntity entity() {
        Object entity = CommandSourceStackProxy.INSTANCE.getEntity(this.handle);
        return entity == null ? null : EntityUtils.adaptNMS(entity);
    }

    @Nullable
    @Override
    public BukkitServerPlayer player() {
        return this.entity() instanceof BukkitServerPlayer player ? player : null;
    }

    @Override
    public String executorName() {
        return CommandSourceStackProxy.INSTANCE.getTextName(this.handle);
    }

    @Override
    public WorldPosition position() {
        return this.position(CommandSourceStackProxy.INSTANCE.getPosition(this.handle));
    }

    @Override
    public WorldPosition anchoredPosition() {
        Object anchor = CommandSourceStackProxy.INSTANCE.getAnchor(this.handle);
        return this.position(EntityAnchorArgumentProxy.AnchorProxy.INSTANCE.apply(anchor, this.handle));
    }

    private WorldPosition position(Object position) {
        Object level = CommandSourceStackProxy.INSTANCE.getLevel(this.handle);
        Object rotation = CommandSourceStackProxy.INSTANCE.getRotation(this.handle);
        return new WorldPosition(
                BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(level)),
                Vec3Proxy.INSTANCE.getX(position),
                Vec3Proxy.INSTANCE.getY(position),
                Vec3Proxy.INSTANCE.getZ(position),
                Vec2Proxy.INSTANCE.getX(rotation),
                Vec2Proxy.INSTANCE.getY(rotation)
        );
    }

    @Override
    public boolean isPlayerSource() {
        return this.sender instanceof Player;
    }

    public boolean canSee(Player target) {
        return this.sender != null && (!(this.sender instanceof Player viewer) || viewer.canSee(target));
    }

    @Override
    public boolean hasPermission(String permission) {
        return this.sender != null && this.sender.hasPermission(permission);
    }

    @Nullable
    @Override
    public Locale locale() {
        if (this.sender instanceof Player player) {
            BukkitServerPlayer source = BukkitAdaptor.adapt(player);
            return source == null ? null : source.selectedLocale();
        }
        return null;
    }

    public void runForSender(Runnable task) {
        if (this.isSenderThread()) {
            task.run();
        } else {
            this.scheduleForSender(task);
        }
    }

    private boolean isSenderThread() {
        if (!VersionHelper.hasFoliaPatch) {
            return Bukkit.isPrimaryThread();
        }
        if (this.caller instanceof Entity entity) {
            return Bukkit.isOwnedByCurrentRegion(entity);
        }
        if (this.senderBlock != null) {
            return Bukkit.isOwnedByCurrentRegion(this.senderBlock);
        }
        return Bukkit.isGlobalTickThread();
    }

    private void scheduleForSender(Runnable task) {
        AbstractBukkitExecutor executor = BukkitCraftEngine.instance().scheduler().platform();
        if (this.caller instanceof Entity entity) {
            executor.run(task, null, entity);
        } else if (this.senderBlock != null) {
            executor.run(task, this.senderBlock.getWorld(), this.senderBlock.getX() >> 4, this.senderBlock.getZ() >> 4);
        } else {
            executor.execute(task);
        }
    }

    @Override
    public void sendMessage(Component message) {
        CommandSender caller = this.caller;
        if (caller == null || CommandSourceStackProxy.INSTANCE.isSilent(this.handle) || message.equals(Component.empty())) {
            return;
        }
        if (caller instanceof ConsoleCommandSender || caller instanceof RemoteConsoleCommandSender || this.isSenderThread()) {
            this.sendFeedback(caller, message);
        } else {
            this.scheduleForSender(() -> this.sendFeedback(caller, message));
        }
    }

    private void sendFeedback(CommandSender caller, Component message) {
        if (caller instanceof Player player) {
            BukkitServerPlayer serverPlayer = BukkitAdaptor.adapt(player);
            if (serverPlayer != null) {
                serverPlayer.sendMessage(message, false);
            }
        } else if (caller instanceof BlockCommandSender || caller instanceof CommandMinecart) {
            Object source = CommandSourceStackProxy.INSTANCE.getSource(this.handle);
            CommandSourceProxy.INSTANCE.sendSystemMessage(source, ComponentUtils.adventureToMinecraft(message));
        } else if (VersionHelper.hasPaperPatch && caller instanceof ConsoleCommandSender) {
            AudienceProxy.INSTANCE.sendMessage(caller, ComponentUtils.adventureToPaperAdventure(message));
        } else {
            caller.sendMessage(LegacyComponentSerializer.legacySection().serialize(message));
        }
    }

    @Override
    public void broadcastToAdmins(Component message) {
        if (CommandSourceStackProxy.INSTANCE.isSilent(this.handle) || message.equals(Component.empty())) {
            return;
        }
        if (this.isSenderThread()) {
            this.broadcastFeedback(message);
        } else {
            this.scheduleForSender(() -> this.broadcastFeedback(message));
        }
    }

    private void broadcastFeedback(Component message) {
        CommandSourceStackProxy stack = CommandSourceStackProxy.INSTANCE;
        Object source = stack.getSource(this.handle);
        if (!CommandSourceProxy.INSTANCE.shouldInformAdmins(source)) {
            return;
        }
        Object component = ComponentUtils.adventureToMinecraft(message);
        if (VersionHelper.isOrAbove26_4) {
            stack.broadcastToAdmins(this.handle, stack.getServer(this.handle), source, stack.getDisplayName(this.handle), component);
        } else {
            stack.broadcastToAdmins(this.handle, component);
        }
    }
}
