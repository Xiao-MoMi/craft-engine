package net.momirealms.craftengine.bukkit.pack;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.network.configuration.ConfigurationTasks;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.ResourcePackUtils;
import net.momirealms.craftengine.core.pack.host.ResourcePackDownloadData;
import net.momirealms.craftengine.core.pack.host.ResourcePackResponseAction;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.plugin.logger.Debugger;
import net.momirealms.craftengine.core.plugin.network.configuration.ConfigurationTask;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.network.ConnectionProxy;
import net.momirealms.craftengine.proxy.minecraft.server.network.ServerCommonPacketListenerImplProxy;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class ResourcePackConfigurationTask implements Consumer<ConfigurationTask> {
    private final BukkitServerPlayer player;
    private final Object listener;
    private final Set<UUID> pending = new HashSet<>();
    @Nullable
    private volatile ConfigurationTask waiting;

    public ResourcePackConfigurationTask(BukkitServerPlayer player) {
        this.player = player;
        this.listener = ConnectionProxy.INSTANCE.getPacketListener(player.connection());
    }

    @Override
    public void accept(ConfigurationTask task) {
        this.player.plugin().packManager().prepareResourcePacks(this.player).whenComplete((packs, error) -> {
            if (!this.isCurrent()) {
                return;
            }
            if (error != null) {
                this.player.plugin().logger().warn(TranslationManager.message("host.get_url_failed", this.player.name()), error);
                task.disconnect(Component.translatable("multiplayer.requiredTexturePrompt.disconnect"));
            } else if (packs.isEmpty()) {
                task.complete();
            } else {
                this.player.plugin().scheduler().platform().run(() -> this.send(task, packs));
            }
        });
    }

    private boolean isCurrent() {
        ConfigurationTasks tasks = this.player.configurationTasks();
        return tasks != null
                && tasks.currentAction() == this
                && this.player.isConfiguring()
                && ConnectionProxy.INSTANCE.getPacketListener(this.player.connection()) == this.listener;
    }

    private void send(ConfigurationTask task, List<ResourcePackDownloadData> packs) {
        if (!this.isCurrent()) {
            return;
        }
        try {
            // 1.20.2 has no pack IDs. Later clients can acknowledge a batch in any order.
            int count = VersionHelper.isOrAbove1_20_3 ? packs.size() : 1;
            for (int i = 0; i < count; i++) {
                UUID id = packs.get(i).uuid();
                this.pending.add(VersionHelper.isOrAbove1_20_3 ? id : null);
                this.player.addResourcePackUUID(id);
            }
            this.waiting = task;
            for (int i = 0; i < count; i++) {
                ResourcePackDownloadData pack = packs.get(i);
                this.player.sendPacket(ResourcePackUtils.createPacket(pack.uuid(), pack.url(), pack.sha1()));
            }
            Debugger.RESOURCE_PACK.debug(() -> "[RP-TRACE] player=" + this.player.name() + " PACKS_SENT count=" + count);
        } catch (Throwable cause) {
            this.fail(task, cause);
        }
    }

    public void handleResponse(@Nullable UUID id, ResourcePackResponseAction action, Object packet) {
        ConfigurationTask task = this.waiting;
        if (task != null) {
            this.player.plugin().scheduler().platform().run(() -> this.applyResponse(task, id, action, packet));
        }
    }

    private void applyResponse(ConfigurationTask task, @Nullable UUID id, ResourcePackResponseAction action, Object packet) {
        if (!this.isCurrent() || !this.pending.contains(id)) {
            return;
        }
        try {
            handleCommonResponse(this.player, this.listener, action, packet);
            if (action.intermediate() || !this.isCurrent()) {
                return;
            }
            if (action == ResourcePackResponseAction.UNKNOWN || action.shouldDisconnect(Config.kickOnDeclined(), Config.kickOnFailedApply())) {
                task.disconnect(Component.translatable("multiplayer.requiredTexturePrompt.disconnect"));
                return;
            }
            this.pending.remove(id);
            if (this.pending.isEmpty()) {
                Debugger.RESOURCE_PACK.debug(() -> "[RP-TRACE] player=" + this.player.name() + " BATCH_COMPLETE");
                task.complete();
            }
        } catch (Throwable cause) {
            this.fail(task, cause);
        }
    }

    public static void handleCommonResponse(BukkitServerPlayer player, Object listener, ResourcePackResponseAction action, Object packet) {
        ServerCommonPacketListenerImplProxy.INSTANCE.handleResourcePackResponse(listener, packet);
        if (VersionHelper.hasPaperPatch && action != ResourcePackResponseAction.UNKNOWN) {
            ConnectionProxy.INSTANCE.setResourcePackStatus(player.connection(), PlayerResourcePackStatusEvent.Status.valueOf(action.name()));
        }
    }

    private void fail(ConfigurationTask task, Throwable cause) {
        this.player.plugin().logger().warn("Failed to deliver resource packs to " + this.player.name(), cause);
        task.disconnect(Component.translatable("multiplayer.requiredTexturePrompt.disconnect"));
    }
}
