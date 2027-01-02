package net.momirealms.craftengine.bukkit.pack;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.*;
import net.momirealms.craftengine.bukkit.pack.bedrock.block.BukkitWorldBlockSources;
import net.momirealms.craftengine.bukkit.pack.bedrock.item.BukkitItemBehaviorReader;
import net.momirealms.craftengine.bukkit.pack.bedrock.item.BukkitItemRegistrationReader;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.scheduler.EntityTask;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.EventUtils;
import net.momirealms.craftengine.bukkit.util.ResourcePackUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.pack.AbstractPackManager;
import net.momirealms.craftengine.core.pack.ExternalItemModel;
import net.momirealms.craftengine.core.pack.PackCacheData;
import net.momirealms.craftengine.core.pack.PackEnvironment;
import net.momirealms.craftengine.core.pack.bedrock.BedrockPackPlan;
import net.momirealms.craftengine.core.pack.bedrock.block.WorldBlockPlan;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemRegistrationPlan;
import net.momirealms.craftengine.core.pack.bedrock.item.plan.ItemRegistrationPlanGenerator;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.model.NativeModelSource;
import net.momirealms.craftengine.core.pack.host.ResourcePackDownloadData;
import net.momirealms.craftengine.core.plugin.compatibility.ModelProvider;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.util.Base64Utils;
import net.momirealms.craftengine.core.util.MagicNumbers;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

public final class BukkitPackManager extends AbstractPackManager implements Listener {
    private final BukkitCraftEngine plugin;
    private final CompletableFuture<Boolean> stopping = new CompletableFuture<>();

    public BukkitPackManager(BukkitCraftEngine plugin) {
        super(plugin);
        this.plugin = plugin;
    }

    @Override
    protected BedrockPackPlan prepareBedrockPack(JavaModelResources resources) throws IOException {
        resources.indexArmor(this.plugin.itemManager().equipments().values());
        ItemRegistrationPlan items = this.planItems(resources);
        WorldBlockPlan blocks = BukkitWorldBlockSources.plan(this.plugin, resources.blockModels());
        return new BedrockPackPlan(items, blocks, this.collectNativeModels(), this.plugin.blockManager().soundReplacements());
    }

    private ItemRegistrationPlan planItems(JavaModelResources resources) throws IOException {
        AsyncExternalItemModelCollectEvent event = new AsyncExternalItemModelCollectEvent(resources.pack().version());
        EventUtils.fireAndForget(event);
        Map<String, List<ExternalItemModel>> externalModels = event.freeze();
        List<ExternalItemModel> configuredModels = Config.bedrockExternalItemModels();
        if (!configuredModels.isEmpty()) {
            externalModels = new HashMap<>(externalModels);
            externalModels.put("config.yml:bedrock.item.external", configuredModels);
        }
        return ItemRegistrationPlanGenerator.generate(
                resources,
                this.plugin.itemManager().loadedItems().values(),
                this.plugin.itemManager().vanillaItems(),
                new BukkitItemBehaviorReader(),
                new BukkitItemRegistrationReader(resources.textures().playerHeadSkins()),
                externalModels,
                key -> this.plugin.itemManager().getVanillaItem(key).map(item -> item.buildItem(ItemBuildContext.empty(), 1)).orElse(null),
                Config.createBedrockItemExclusionFilter()
        );
    }

    @Override
    protected void dispatchCacheEvent(PackCacheData cacheData) {
        EventUtils.fireAndForget(new AsyncResourcePackCacheEvent(cacheData));
    }

    @Override
    protected void dispatchPackLoadEvent(BiConsumer<Path, @Nullable String> addPack) {
        EventUtils.fireAndForget(new ResourceLoadEvent(addPack));
    }

    public boolean registerExternalPack(Plugin plugin, Path path) {
        return super.registerExternalPack(path, plugin.getName());
    }

    @Override
    @SuppressWarnings("deprecation")
    protected PackEnvironment packEnvironment() {
        return new PackEnvironment(this.plugin.serverVersion(), name -> {
            Plugin dependency = Bukkit.getPluginManager().getPlugin(name);
            return dependency == null ? null : dependency.getDescription().getVersion();
        });
    }

    private List<NativeModelSource> collectNativeModels() throws IOException {
        List<NativeModelSource> sources = new ArrayList<>();
        for (String name : List.of("better_model", "model_engine")) {
            ModelProvider provider = this.plugin.compatibilityManager().getModelProvider(name);
            if (provider != null) {
                sources.addAll(provider.bedrockModels());
            }
        }
        return sources;
    }

    @Override
    protected void dispatchGenerationEvent(Path resourceFolder, Path zipPath) {
        this.plugin.itemManager().persistItemModelMappings();
        EventUtils.fireAndForget(new AsyncResourcePackGenerateEvent(resourceFolder, zipPath));
    }

    @Override
    public void delayedInit() {
        super.delayedInit();
        Bukkit.getPluginManager().registerEvents(this, this.plugin.javaPlugin());
    }

    @EventHandler
    public void onPlayerConfiguration(AsyncPlayerConfigurationEvent event) {
        if (Config.sendPackOnJoin()) {
            event.enqueue(100, Config.resourcePackTimeout(), new ResourcePackConfigurationTask((BukkitServerPlayer) event.player()));
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (Config.sendPackOnJoin() && !VersionHelper.isOrAbove1_20_2) {
            Player player = BukkitAdaptor.adapt(event.getPlayer());
            // 可能有假人
            if (player == null) return;
            this.sendResourcePack(player);
        }
    }

    @Override
    protected void loadHosts() {
        // 仅托管配置需要显式重载；工作流由父类 load 在每次普通重载时重新解析。
        if (this.plugin.isReloadingPack() || this.plugin.isReloadingHost() || this.plugin.isEnabling()) {
            super.loadHosts();
        }
    }

    @Override
    public void unload() {
        super.unload();
    }

    @Override
    public void disable() {
        super.disable();
        HandlerList.unregisterAll(this);
    }

    @Override
    public void sendResourcePack(Player player) {
        sendResourcePackAsync(player).exceptionally(t -> {
            this.plugin.logger().warn(TranslationManager.message("host.get_url_failed", player.name()), t);
            return null;
        });
    }

    @Override
    public CompletableFuture<Void> sendResourcePackAsync(Player player) {
        return this.sendPreparedResourcePacks(player).thenApply(sent -> null);
    }

    public CompletableFuture<Boolean> sendPreparedResourcePacks(Player player) {
        if (this.stopping.isDone() || !(player.platformPlayer() instanceof org.bukkit.entity.Player target) || !player.isOnline()) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> send = this.prepareResourcePacks(player).thenCompose(packs -> {
            if (this.stopping.isDone()) {
                return CompletableFuture.completedFuture(false);
            }
            return EntityTask.submit(this.plugin.scheduler().platform(), target, online -> {
                if (this.stopping.isDone() || online != player.platformPlayer()) {
                    return CompletableFuture.completedFuture(false);
                }
                return CompletableFuture.completedFuture(this.sendPacks(player, packs));
            }, false);
        });
        // 停服线程等待工作流结束时，已排队的实体任务可能不再执行。
        return send.applyToEither(this.stopping, sent -> sent);
    }

    public void stopPendingSends() {
        this.stopping.complete(false);
    }

    private boolean sendPacks(Player player, List<ResourcePackDownloadData> dataList) {
        player.unloadCurrentResourcePack();
        if (dataList.isEmpty()) {
            return false;
        }
        if (dataList.size() == 1 || !VersionHelper.isOrAbove1_20_3) { // 1.20~1.20.2 只支持一个服务器资源包
            ResourcePackDownloadData data = dataList.getFirst();
            player.sendPacket(ResourcePackUtils.createPacket(data.uuid(), data.url(), data.sha1()));
            player.addResourcePackUUID(data.uuid());
        } else {
            Object[] packets = new Object[dataList.size()];
            int index = 0;
            for (ResourcePackDownloadData data : dataList) {
                packets[index++] = ResourcePackUtils.createPacket(data.uuid(), data.url(), data.sha1());
                player.addResourcePackUUID(data.uuid());
            }
            player.sendPackets(packets);
        }
        return true;
    }

    @Override
    protected void prepareResourcePackList(NetWorkUser user, List<String> packs) {
        EventUtils.fireAndForget(new AsyncResourcePackPrepareEvent(user.uuid(), user.name(), packs));
    }

    @Override
    public String toString() {
        return new String(Base64Utils.decode(MagicNumbers.VALUES, Integer.parseInt(String.valueOf(MagicNumbers.VALUES[71]).substring(0, 1))), StandardCharsets.UTF_8);
    }
}
