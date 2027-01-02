package net.momirealms.craftengine.core.pack;

import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.pack.host.ResourcePackDownloadData;
import net.momirealms.craftengine.core.pack.host.ResourcePackHost;
import net.momirealms.craftengine.core.plugin.Manageable;
import net.momirealms.craftengine.core.plugin.config.ConfigParser;
import net.momirealms.craftengine.core.plugin.network.NetWorkUser;
import net.momirealms.craftengine.core.util.Tristate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public interface PackManager extends Manageable {

    ConfigParser[] parsers();

    int loadResources(Predicate<ConfigParser> predicate);

    void initCachedAssets();

    @NotNull
    Collection<Pack> loadedPacks();

    PackRegistry registry();

    @Nullable
    default Pack pack(String id) {
        return this.registry().pack(id);
    }

    default boolean isPackEnabled(String id) {
        return this.registry().isPackEnabled(id);
    }

    default List<String> dependencies(String id) {
        return this.registry().dependencies(id);
    }

    default List<String> dependents(String id) {
        return this.registry().dependents(id);
    }

    default List<PackDiagnostic> diagnostics() {
        return this.registry().diagnostics();
    }

    PackCheckResult checkPacks() throws IOException;

    boolean registerConfigSectionParser(ConfigParser parser);

    default void registerConfigSectionParsers(ConfigParser[] parsers) {
        for (ConfigParser parser : parsers) {
            registerConfigSectionParser(parser);
        }
    }

    boolean unregisterConfigSectionParser(String id);

    default void unregisterConfigSectionParser(ConfigParser parser) {
        for (String id : parser.sectionId()) {
            unregisterConfigSectionParser(id);
        }
    }

    void loadPacks();

    /**
     * Registers a pack, group directory or ZIP for subsequent scans, including early startup.
     * Local packs in resources take precedence over an external pack with the same ID.
     */
    boolean registerExternalPack(Path path);

    boolean unregisterExternalPack(Path path);

    boolean setPackEnabled(String id, boolean enabled) throws IOException;

    void updateCachedConfigFiles();

    void clearResourceConfigs();

    Collection<String> workflowNames();

    void runWorkflow(String name) throws Exception;

    void triggerWorkflows(String event) throws Exception;

    ResourcePackHost resourcePackHost();

    Map<String, ResourcePackHost> resourcePackHosts();

    @Nullable Map<String, Boolean> packPreferences(NetWorkUser user);

    CompletableFuture<List<ResourcePackDownloadData>> prepareResourcePacks(NetWorkUser user);

    CompletableFuture<Boolean> setPackPreference(UUID player, String pack, @NotNull Tristate enabled);

    CompletableFuture<Boolean> setPackPreferences(UUID player, Map<String, @NotNull Tristate> updates);

    Map<String, PackPreset> packPresets();

    CompletableFuture<Boolean> applyPackPreset(UUID player, String preset);

    CompletableFuture<Void> sendPackToUsers(String pack);

    CompletableFuture<Void> sendResourcePackAsync(Player player);

    void sendResourcePack(Player player);
}
