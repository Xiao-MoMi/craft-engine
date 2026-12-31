package net.momirealms.craftengine.core.plugin.config;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bedrock.BedrockPackMetadata;
import net.momirealms.craftengine.core.attribute.damage.DamageIndicator;
import net.momirealms.craftengine.core.attribute.damage.DamageIndicators;
import net.momirealms.craftengine.core.attribute.damage.DamageVisibility;
import net.momirealms.craftengine.core.entity.furniture.ColliderType;
import net.momirealms.craftengine.core.font.OffsetFont;
import net.momirealms.craftengine.core.item.ItemKeys;
import net.momirealms.craftengine.core.item.network.encrypt.AESGCM;
import net.momirealms.craftengine.core.item.network.encrypt.ChaCha20;
import net.momirealms.craftengine.core.item.network.encrypt.ItemCrypto;
import net.momirealms.craftengine.core.item.network.encrypt.Xor;
import net.momirealms.craftengine.core.item.setting.value.EquipmentFallback;
import net.momirealms.craftengine.core.pack.AbstractPackManager;
import net.momirealms.craftengine.core.pack.ExternalItemModel;
import net.momirealms.craftengine.core.pack.bedrock.font.GuiGlyphSelector;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockEntityDye;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockEntitySettings;
import net.momirealms.craftengine.core.pack.bedrock.scoreboard.BedrockSidebarConfig;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockFlipbookSettings;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.pack.conflict.resolution.ConditionalResolution;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DOptions;
import net.momirealms.craftengine.core.pack.host.HttpClientManager;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.PluginProperties;
import net.momirealms.craftengine.core.plugin.context.number.ConstantNumberProvider;
import net.momirealms.craftengine.core.plugin.context.number.NumberProvider;
import net.momirealms.craftengine.core.plugin.context.number.NumberProviders;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.plugin.logger.filter.DisconnectLogFilter;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.chunk.storage.CompressionMethod;
import net.momirealms.craftengine.core.world.chunk.storage.StorageType;
import net.momirealms.sparrow.yaml.SparrowYaml;
import net.momirealms.sparrow.yaml.YamlDocument;
import net.momirealms.sparrow.yaml.route.Route;
import net.momirealms.sparrow.yaml.upgrade.YamlUpgradeBuilder;
import net.momirealms.sparrow.yaml.upgrade.YamlUpgradePipeline;
import net.momirealms.sparrow.yaml.upgrade.version.NumberVersionMatcher;
import org.jetbrains.annotations.Nullable;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class Config {
    private static final String[] ITEM_MODEL = ConfigKeys.of("item_model");
    private static final Set<Key> DEFAULT_HEAD_MODELS = Set.of(Key.of("default:gui_head_size_1"), Key.of("default:gui_head_size_4"));
    private static Config instance;
    private final CraftEngine plugin;
    private final Path configFilePath;
    private final String configVersion;
    private final SparrowYaml yaml;
    private YamlDocument config;
    private long lastModified;
    private long size;

    private boolean firstTime = true;
    private boolean checkUpdate;
    private boolean metrics;
    private Locale forcedLocale;

    private boolean misc$filterConfigurationPhaseDisconnect;
    private boolean misc$delayConfigurationLoad;
    private boolean misc$multi_threaded_configuration_load;
    private boolean misc$inject_packet_vents;
    private boolean misc$hook_axiom_paper;

    private boolean scripting$js$enable;
    private String scripting$js$engine;
    private boolean scripting$js$nashorn_compat;
    private boolean scripting$js$strict;

    private boolean debug$common;
    private boolean debug$packet;
    private boolean debug$item;
    private boolean debug$furniture;
    private boolean debug$resource_pack;
    private boolean debug$block;
    private boolean debug$entity_culling;
    private boolean debug$chunk;
    private boolean debug$print_stack_trace;
    private Set<String> debug$ignored_packets;

    private boolean resource_pack$remove_tinted_leaves_particle;
    private boolean resource_pack$generate_mod_assets;
    private boolean resource_pack$override_uniform_font;
    private List<ConditionalResolution> resource_pack$duplicated_files_handler;
    private List<String> resource_pack$merge_external_folders;
    private List<String> resource_pack$merge_external_zips;
    private List<Pattern> resource_pack$exclude_files = List.of();
    private Set<String> resource_pack$exclude_file_extensions;
    private boolean resource_pack$follow_symbolic_links;
    private boolean resource_pack$cache_resource_files;
    private String resource_pack$description;

    private boolean resource_pack$protection$crash_tools$method_1;
    private boolean resource_pack$protection$crash_tools$method_2;
    private boolean resource_pack$protection$crash_tools$method_3;
    private boolean resource_pack$protection$crash_tools$method_4;
    private boolean resource_pack$protection$crash_tools$method_5;
    private boolean resource_pack$protection$crash_tools$method_6;
    private boolean resource_pack$protection$crash_tools$method_7;
    private boolean resource_pack$protection$crash_tools$method_8;
    private boolean resource_pack$protection$crash_tools$method_9;

    private boolean resource_pack$validation$fix_model_uv_out_of_bounds;
    private boolean resource_pack$validation$fix_model_display_out_of_bounds;
    private boolean resource_pack$validation$fix_atlas;
    private boolean resource_pack$validation$fix_missing_texture;
    private boolean resource_pack$validation$fix_missing_particle_texture;
    private boolean resource_pack$validation$fallback_models$fix_textures_format;
    private boolean resource_pack$validation$fallback_models$fix_element_rotation_angle;
    private boolean resource_pack$exclude_core_shaders;

    public boolean resource_pack$pack_squash$enable;
    public Path resource_pack$pack_squash$software_path;
    public Path resource_pack$pack_squash$config_path;

    private boolean resource_pack$protection$obfuscation$enable;
    private long resource_pack$protection$obfuscation$seed;
    private boolean resource_pack$protection$fake_directory;
    private boolean resource_pack$protection$escape_json;
    private boolean resource_pack$protection$break_texture;
    private boolean resource_pack$protection$obfuscation$path$anti_unzip;
    private boolean resource_pack$protection$incorrect_crc;
    private boolean resource_pack$protection$fake_file_size;
    private NumberProvider resource_pack$protection$obfuscation$overlay$length;
    private NumberProvider resource_pack$protection$obfuscation$namespace$length;
    private int resource_pack$protection$obfuscation$namespace$amount;
    private String resource_pack$protection$obfuscation$path$block_source;
    private String resource_pack$protection$obfuscation$path$item_source;
    private NumberProvider resource_pack$protection$obfuscation$path$depth;
    private NumberProvider resource_pack$protection$obfuscation$path$length;
    private boolean resource_pack$protection$obfuscation$item_model$enable;
    private boolean resource_pack$protection$obfuscation$item_model$use_cache;
    private int resource_pack$protection$obfuscation$atlas$images_per_canvas;
    private String resource_pack$protection$obfuscation$atlas$prefix;
    private List<String> resource_pack$protection$obfuscation$bypass_textures;
    private List<String> resource_pack$protection$obfuscation$bypass_models;
    private List<String> resource_pack$protection$obfuscation$bypass_sounds;
    private List<String> resource_pack$protection$obfuscation$bypass_equipments;
    private List<String> resource_pack$protection$obfuscation$bypass_item_models;

    private int resource_pack$optimization$cache_size;
    private boolean resource_pack$optimization$texture$enable;
    private Set<String> resource_pack$optimization$texture$exlude;
    private int resource_pack$optimization$texture$zopfli_iterations;
    private boolean resource_pack$optimization$json$enable;
    private Set<String> resource_pack$optimization$json$exclude;

    private MinecraftVersion resource_pack$supported_version$min;
    private MinecraftVersion resource_pack$supported_version$max;
    private String resource_pack$overlay_format;

    private boolean resource_pack$delivery$kick_if_declined;
    private boolean resource_pack$delivery$kick_if_failed_to_apply;
    private boolean resource_pack$delivery$send_on_join;
    private boolean resource_pack$delivery$strict_player_uuid_validation;
    private boolean resource_pack$delivery$proxy$enable;
    private int resource_pack$delivery$proxy$port;
    private String resource_pack$delivery$proxy$host;
    private String resource_pack$delivery$proxy$username;
    private String resource_pack$delivery$proxy$password;
    private String resource_pack$delivery$proxy$scheme;
    private Component resource_pack$delivery$prompt;

    private int chunk_system$compression_method;
    private boolean chunk_system$force_timed_cache;
    private volatile boolean chunk_system$async_snapshot_save;
    private boolean chunk_system$restore_vanilla_blocks_on_chunk_unload;
    private boolean chunk_system$restore_custom_blocks_on_chunk_load;
    private boolean chunk_system$sync_custom_blocks_on_chunk_load;
    private boolean chunk_system$injection$target;
    private boolean chunk_system$process_invalid_furniture$enable;
    private Map<String, String> chunk_system$process_invalid_furniture$mapping;
    private boolean chunk_system$process_invalid_blocks$enable;
    private Map<String, String> chunk_system$process_invalid_blocks$mapping;
    private StorageType chunk_system$storage_type;
    private List<Pattern> chunk_system$blacklisted_worlds = List.of();
    private boolean chunk_system$generation$noise;
    private boolean chunk_system$generation$structure;
    private boolean chunk_system$generation$surface;
    private boolean chunk_system$generation$carver;
    private boolean chunk_system$generation$feature;

    private boolean attribute$enable;
    private boolean attribute$health_scaling$enable;
    private double attribute$health_scaling$threshold;
    private double attribute$health_scaling$visual_max_health;

    private boolean damage_indicator$enable;
    private boolean damage_indicator$delay_one_tick;
    private DamageVisibility damage_indicator$default_visibility;
    private boolean damage_indicator$disable_vanilla_particles;
    private LazyReference<List<DamageIndicator>> damage_indicator$schemes = LazyReference.untilNotNull(List::of);

    private boolean furniture$hide_base_entity;
    private ColliderType furniture$collision_entity_type;
    private boolean furniture$light_system;

    private boolean block$sound_system$enable;
    private boolean block$sound_system$process_cancelled_events$step;
    private boolean block$sound_system$process_cancelled_events$break;
    private String block$sound_system$silent_sound_path;
    private boolean block$simplify_adventure_break_check;
    private int block$mining_prediction_interval;
    private boolean block$correct_piston_movement_prediction;
    private boolean block$simplify_adventure_place_check;
    private boolean block$predict_breaking;
    private int block$predict_breaking_interval;
    private double block$extended_interaction_range;
    private Key block$deceive_bukkit_material$default;
    private Map<Integer, Key> block$deceive_bukkit_material$overrides;
    private int block$serverside_blocks = -1;
    private boolean block$inject_bukkit_material;
    private boolean block$light_system$async_update;
    private boolean block$light_system$enable;

    private boolean recipe$enable;
    private boolean recipe$force_sync_reload;
    private boolean recipe$reload_on_all = true;
    private boolean recipe$disable_vanilla_recipes$all;
    private boolean recipe$unlock_on_ingredient_obtained;
    private Set<Key> recipe$disable_vanilla_recipes$list;
    private boolean recipe$unlock_on_join$all;
    private Set<Key> recipe$unlock_on_join$list;
    private List<String> recipe$ingredient_sources;
    private boolean recipe$inject_block_entities;

    private List<String> entity$id_sources;
    private boolean entity$custom_entity$enable;
    private boolean entity$tracking$enable;
    private boolean entity$tracking$whitelist;
    private Set<Key> entity$tracking$list;

    private boolean image$illegal_characters_filter$command;
    private boolean image$illegal_characters_filter$chat;
    private boolean image$illegal_characters_filter$anvil;
    private boolean image$illegal_characters_filter$sign;
    private boolean image$illegal_characters_filter$book;
    private OffsetFont image$shift;
    private int image$codepoint_starting_value$default;
    private Map<Key, Integer> image$codepoint_starting_value$overrides;

    private boolean network$intercept_packets$system_chat;
    private boolean network$intercept_packets$tab_list;
    private boolean network$intercept_packets$actionbar;
    private boolean network$intercept_packets$title;
    private boolean network$intercept_packets$bossbar;
    private boolean network$intercept_packets$container;
    private boolean network$intercept_packets$team;
    private boolean network$intercept_packets$scoreboard;
    private boolean network$intercept_packets$entity_data;
    private boolean network$intercept_packets$player_info;
    private boolean network$intercept_packets$set_score;
    private boolean network$intercept_packets$item;
    private boolean network$intercept_packets$advancement;
    private boolean network$intercept_packets$player_chat;
    private boolean network$intercept_packets$combat_kill;
    private boolean network$intercept_packets$dialog;
    private boolean network$disable_item_operations;
    private boolean network$minimize_item_packets;
    private boolean network$disable_chat_report;
    private boolean network$mod_channel$requires_permission;
    private boolean network$mod_channel$logging_permission_denied;
    private int network$mod_channel$creative_tab_max_items_per_packet = 10;
    private int network$mod_channel$visual_block_states_max_per_packet = 5000;
    private boolean network$item_crypto$enable;
    private boolean network$performance_mode$item;
    private boolean network$performance_mode$entity;
    private boolean network$performance_mode$text;

    private boolean item$client_bound_model;
    private boolean item$non_italic_tag;
    private boolean item$update_triggers$attack;
    private boolean item$update_triggers$click_in_inventory;
    private boolean item$update_triggers$drop;
    private boolean item$update_triggers$pick_up;
    private int item$update_triggers$join = -1;
    private boolean item$update_triggers$quit;
    private int item$custom_model_data_starting_value$default;
    private Map<Key, Integer> item$custom_model_data_starting_value$overrides;
    private Map<Key, Integer> item$break_power;
    private boolean item$always_use_item_model;
    private boolean item$always_use_custom_model_data;
    private boolean item$always_generate_model_overrides;
    private boolean item$collect_legacy_custom_model_data;
    private Key item$default_material = ItemKeys.NETHER_BRICK;
    private boolean item$default_drop_display$enable = false;
    private String item$default_drop_display$format = null;
    private boolean item$data_fixer_upper$enable = true;
    private int item$data_fixer_upper$fallback_version = VersionHelper.WORLD_VERSION;

    private String equipment$sacrificed_vanilla_armor$type;
    private Key equipment$sacrificed_vanilla_armor$asset_id;
    private Key equipment$sacrificed_vanilla_armor$humanoid;
    private Key equipment$sacrificed_vanilla_armor$humanoid_leggings;
    private Equipment3DOptions equipment$3d;
    private boolean equipment$3d$lod$enable;
    private double equipment$3d$lod$distance;

    private boolean emoji$contexts$chat;
    private boolean emoji$contexts$book;
    private boolean emoji$contexts$anvil;
    private boolean emoji$contexts$sign;
    private int emoji$max_emojis_per_parse;

    private boolean client_optimization$entity_culling$enable;
    private int client_optimization$entity_culling$view_distance;
    private int client_optimization$entity_culling$threads;
    private volatile int client_optimization$entity_culling$check_interval;
    private boolean client_optimization$entity_culling$ray_tracing;
    private boolean client_optimization$entity_culling$update_display_view_range;
    private boolean client_optimization$entity_culling$keep_invisible_hitboxes;
    private boolean client_optimization$entity_culling$rate_limiting$enable;
    private int client_optimization$entity_culling$rate_limiting$bucket_size;
    private int client_optimization$entity_culling$rate_limiting$restore_per_tick;

    private boolean bedrock$enable = true;
    private PocketContainerLayout bedrock$container$pocket_layout = PocketContainerLayout.CLASSIC;
    private int bedrock$title$layer;
    private boolean bedrock$title$use_java_layout;
    private boolean bedrock$tooltip$use_java_layout;
    private boolean bedrock$chat$use_java_layout;
    private boolean bedrock$player_list$use_java_layout;
    private int bedrock$player_list$refresh_interval_ticks = 1;
    private boolean bedrock$bossbar$use_java_layout = true;
    private BedrockSidebarConfig bedrock$scoreboard = BedrockSidebarConfig.DEFAULT;
    private List<ExternalItemModel> bedrock$item$external = List.of();
    private BedrockEntitySettings bedrockEntities = BedrockEntitySettings.DEFAULT;
    private int bedrock$display_entity$max_shapes_per_entity;
    private Set<Key> bedrock$display_entity$vanilla_items = Set.of();
    private List<String> bedrock$display_entity$vanilla_blocks = List.of();
    private BedrockPack bedrock$main_pack;
    private BedrockPack bedrock$shared_pack;
    private BedrockPack bedrock$viewer_pack;
    private boolean bedrock$ui$convert_java_textures;
    private boolean bedrock$ui$integration$betterhud$enable;
    private boolean bedrock$ui$integration$betterhud$rendered;
    private int bedrock$ui$integration$betterhud$refresh_interval_ticks = 2;
    private int bedrock$ui$integration$betterhud$static_gui_scale = 1;
    private Set<Key> bedrock$font$exclude_fonts = Set.of();
    private List<Pattern> bedrock$font$exclude_font_patterns = List.of();
    private Map<Key, List<GuiGlyphSelector>> bedrock$font$guiOnly = Map.of();
    private Map<Key, Integer> bedrock$font$verticalOffsets = Map.of();
    private int bedrock$item$icon_size;
    private int bedrock$item$max_variants;
    private volatile boolean bedrock$item$player_heads$auto_collect;
    private Set<Key> bedrock$item$player_heads$models = DEFAULT_HEAD_MODELS;
    private int bedrock$item$player_heads$max_collected = 512;
    private int bedrock$item$player_heads$decay_days = 3;
    private Set<Key> bedrock$item$exclude_items = Set.of();
    private List<Pattern> bedrock$item$exclude_item_patterns = List.of();
    private BedrockTextureRescaleSettings bedrock$texture_rescale = BedrockTextureRescaleSettings.DEFAULT;
    private BedrockFlipbookSettings bedrock$flipbook = BedrockFlipbookSettings.DEFAULT;
    private boolean bedrock$item$creative_inventory_packet$enable = true;
    private boolean bedrock$item$creative_inventory_packet$async = true;
    private BedrockEntityDye displayDye = new BedrockEntityDye(10, List.of());
    private Map<Key, BedrockEntityDye> displayDyeOverrides = Map.of();
    private String bedrock$additional_identification$name_prefix;
    private boolean bedrock$additional_identification$floodgate_uuid;
    private boolean bedrock$additional_identification$geyser_brand;

    public Config(CraftEngine plugin) {
        this.plugin = plugin;
        this.configVersion = PluginProperties.getValue("config");
        this.configFilePath = this.plugin.dataFolderPath().resolve("config.yml");
        this.yaml = SparrowYaml.builder().build();
        instance = this;
    }

    public boolean updateConfigCache() {
        if (!Files.exists(this.configFilePath)) {
            this.plugin.saveResource("config.yml");
        }
        try {
            BasicFileAttributes attributes = Files.readAttributes(this.configFilePath, BasicFileAttributes.class);
            long lastModified = attributes.lastModifiedTime().toMillis();
            long size = attributes.size();
            if (lastModified == this.lastModified && size == this.size && this.config != null) {
                return false;
            }

            YamlDocument loadedConfig;
            try (InputStream inputStream = Files.newInputStream(this.configFilePath)) {
                loadedConfig = this.yaml.load(inputStream);
            }
            if (!this.configVersion.equals(ConfigVersionExtractor.INSTANCE.extractVersion(loadedConfig))) {
                loadedConfig = this.updateConfigVersion(loadedConfig);
            }

            this.config = loadedConfig;
            this.updateConfigFileAttributes();
            return true;
        } catch (IOException e) {
            this.plugin.logger().error("Failed to update config.yml", e);
        }
        return false;
    }

    public void load() {
        boolean isUpdated = updateConfigCache();
        if (isUpdated) {
            loadFullSettings();
        }
    }

    private YamlDocument updateConfigVersion(YamlDocument loadedConfig) throws IOException {
        YamlDocument upgradedConfig;
        try (InputStream defaultInputStream = this.plugin.resourceStream("config.yml")) {
            if (defaultInputStream == null) {
                throw new IOException("Embedded config.yml not found");
            }
            YamlUpgradePipeline pipeline = mainConfigUpgradePipeline();
            upgradedConfig = pipeline.upgrade(
                    loadedConfig,
                    this.yaml.load(defaultInputStream),
                    List.of(
                            YamlUtils.route("storage"),
                            YamlUtils.route("resource-pack.packs"),
                            YamlUtils.route("resource-pack.presets"),
                            YamlUtils.route("resource-pack.self-host"),
                            YamlUtils.route("resource-pack.workflows"),
                            YamlUtils.route("chunk-system.process-invalid-blocks.convert"),
                            YamlUtils.route("chunk-system.process-invalid-furniture.convert"),
                            YamlUtils.route("item.custom-model-data-starting-value.overrides"),
                            YamlUtils.route("item.break-power"),
                            YamlUtils.route("item.global-network-processors"),
                            YamlUtils.route("damage-indicator.schemes"),
                            YamlUtils.route("bedrock.font.vertical-offsets"),
                            YamlUtils.route("bedrock.font.gui-only-glyphs"),
                            YamlUtils.route("bedrock.texture-rescale.rules"),
                            YamlUtils.route("block.deceive-bukkit-material.overrides")
                    )
            );
        }
        try {
            upgradedConfig.save(this.configFilePath);
        } catch (IOException e) {
            this.plugin.logger().warn("Could not save config.yml", e);
        }
        return upgradedConfig;
    }

    public static YamlUpgradeBuilder yamlUpgradeBuilder() {
        return YamlUpgradePipeline.builder().versionExtractor(ConfigVersionExtractor.INSTANCE);
    }

    static YamlUpgradePipeline mainConfigUpgradePipeline() {
        Route legacy = YamlUtils.route("bedrock.font.exclude");
        Route patterns = YamlUtils.route("bedrock.font.exclude-font-patterns");
        Route workflows = YamlUtils.route("resource-pack.workflows");
        Route publishHeads = YamlUtils.route("resource-pack.workflows.publish_geyser_heads");
        return yamlUpgradeBuilder()
                .addPatch(NumberVersionMatcher.of(157), patch -> patch
                        .patch((defaults, local, context) -> {
                            if (local.getValue(legacy) instanceof List<?> previous && local.getValue(patterns) instanceof List<?> current) {
                                Set<Object> merged = new LinkedHashSet<>(current);
                                merged.addAll(previous);
                                local.set(patterns, new ArrayList<>(merged));
                                local.removeNode(legacy);
                            }
                            return local;
                        })
                        .relocate(legacy, patterns))
                .addPatch(NumberVersionMatcher.of(160), patch -> patch
                        .relocate(YamlUtils.route("bedrock.ui.tooltip-style"), YamlUtils.route("bedrock.tooltip.use-java-layout"))
                        .relocate(YamlUtils.route("bedrock.title.force-java-layout"), YamlUtils.route("bedrock.title.use-java-layout")))
                .addPatch(NumberVersionMatcher.of(164), patch -> patch.patch((defaults, local, context) -> {
                    if (local.contains(workflows) && !local.contains(publishHeads)) {
                        local.set(publishHeads, defaults.getNodeOrNull(publishHeads));
                    }
                    return local;
                }))
                .updateComments(true)
                .deleteRemovedNodes(true)
                .build();
    }

    private void updateConfigFileAttributes() throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(this.configFilePath, BasicFileAttributes.class);
        this.lastModified = attributes.lastModifiedTime().toMillis();
        this.size = attributes.size();
    }

    public void loadForcedLocale() {
        YamlUtils.Reader config = YamlUtils.reader(settings());
        this.forcedLocale = TranslationManager.parseLocale(config.getString("forced-locale", ""));
    }

    @SuppressWarnings("DuplicatedCode")
    public void loadFullSettings() {
        List<ResourceException> errors = new ArrayList<>();
        CollectingConfigReader config = new CollectingConfigReader(settings(), this.configFilePath, errors);
        this.forcedLocale = TranslationManager.parseLocale(config.getString("forced-locale", ""));
        this.misc$delayConfigurationLoad = config.getBoolean("misc.delay-configuration-load", true);
        this.misc$multi_threaded_configuration_load = config.getBoolean("misc.multi-threaded-configuration-load", true);
        this.misc$inject_packet_vents = config.getBoolean("misc.inject-packetevents", false);
        this.misc$hook_axiom_paper = config.getBoolean("misc.hook-axiompaper", true);

        // scripting
        this.scripting$js$enable = config.getBoolean("scripting.js.enable", false);
        this.scripting$js$engine = config.getString("scripting.js.engine", "nashorn");
        this.scripting$js$nashorn_compat = config.getBoolean("scripting.js.nashorn-compat", true);
        this.scripting$js$strict = config.getBoolean("scripting.js.strict", true);

        // basics
        this.metrics = config.getBoolean("metrics", false);
        this.checkUpdate = config.getBoolean("update-checker", false);
        this.misc$filterConfigurationPhaseDisconnect = config.getBoolean("misc.filter-configuration-phase-disconnect", false);
        DisconnectLogFilter.instance().setEnable(misc$filterConfigurationPhaseDisconnect);

        // debug
        this.debug$common = config.getBoolean("debug.common", false);
        this.debug$packet = config.getBoolean("debug.packet", false);
        this.debug$item = config.getBoolean("debug.item", false);
        this.debug$furniture = config.getBoolean("debug.furniture", false);
        this.debug$resource_pack = config.getBoolean("debug.resource-pack", false);
        this.debug$block = config.getBoolean("debug.block", false);
        this.debug$entity_culling = config.getBoolean("debug.entity-culling", false);
        this.debug$chunk = config.getBoolean("debug.chunk", false);
        this.debug$ignored_packets = new HashSet<>(config.getStringList("debug.ignored-packets"));
        this.debug$print_stack_trace = config.getBoolean("debug.print-stack-trace", false);

        // resource pack
        this.resource_pack$description = config.getString("resource-pack.description", "<gray>CraftEngine ResourcePack</gray>");
        this.resource_pack$override_uniform_font = config.getBoolean("resource-pack.override-uniform-font", false);
        this.resource_pack$generate_mod_assets = config.getBoolean("resource-pack.generate-mod-assets", false);
        this.resource_pack$remove_tinted_leaves_particle = config.getBoolean("resource-pack.remove-tinted-leaves-particle", true);
        this.resource_pack$supported_version$min = config.read("resource-pack.supported-version.min", Config::getVersion, VersionHelper.MINECRAFT_VERSION);
        this.resource_pack$supported_version$max = config.read("resource-pack.supported-version.max", Config::getVersion, getVersion("latest"));
        if (this.resource_pack$supported_version$min.isAbove(this.resource_pack$supported_version$max)) {
            config.error("resource-pack.supported-version.min", "config.version_order");
            this.resource_pack$supported_version$min = this.resource_pack$supported_version$max;
        }
        this.resource_pack$merge_external_folders = config.getStringList("resource-pack.merge-external-folders");
        this.resource_pack$merge_external_zips = config.getStringList("resource-pack.merge-external-zip-files");
        this.resource_pack$exclude_files = config.getPatterns("resource-pack.exclude-files");
        this.resource_pack$exclude_file_extensions = new HashSet<>(config.getStringList("resource-pack.exclude-file-extensions"));
        this.resource_pack$follow_symbolic_links = config.getBoolean("resource-pack.follow-symbolic-links", true);
        this.resource_pack$cache_resource_files = config.getBoolean("resource-pack.cache-resource-files", true);
        this.resource_pack$delivery$send_on_join = config.getBoolean("resource-pack.delivery.send-on-join", true);
        this.resource_pack$delivery$kick_if_declined = config.getBoolean("resource-pack.delivery.kick-if-declined", true);
        this.resource_pack$delivery$kick_if_failed_to_apply = config.getBoolean("resource-pack.delivery.kick-if-failed-to-apply", true);
        this.resource_pack$delivery$strict_player_uuid_validation = config.getBoolean("resource-pack.delivery.strict-player-uuid-validation", true);
        this.resource_pack$delivery$proxy$enable = config.getBoolean("resource-pack.delivery.proxy.enable", false);
        this.resource_pack$delivery$proxy$port = config.getInt("resource-pack.delivery.proxy.port", 7890, 0, 65535);
        this.resource_pack$delivery$proxy$host = config.getString("resource-pack.delivery.proxy.host", "localhost");
        this.resource_pack$delivery$proxy$username = config.getString("resource-pack.delivery.proxy.username", "");
        this.resource_pack$delivery$proxy$password = config.getString("resource-pack.delivery.proxy.password", "");
        this.resource_pack$delivery$proxy$scheme = config.getString("resource-pack.delivery.proxy.scheme", "http");
        HttpClientManager.init(
                this.resource_pack$delivery$proxy$enable,
                this.resource_pack$delivery$proxy$host,
                this.resource_pack$delivery$proxy$port,
                this.resource_pack$delivery$proxy$username,
                this.resource_pack$delivery$proxy$password
        );
        this.resource_pack$delivery$prompt = config.read("resource-pack.delivery.prompt", value -> AdventureHelper.miniMessage().deserialize(CollectingConfigReader.string(value)), AdventureHelper.miniMessage().deserialize("<yellow>To fully experience our server, please accept our custom resource pack.</yellow>"));
        this.resource_pack$pack_squash$enable = config.getBoolean("resource-pack.pack-squash.enable", false);
        this.resource_pack$pack_squash$software_path = config.read("resource-pack.pack-squash.software-path", value -> resolvePath(CollectingConfigReader.string(value)), resolvePath("./packsquash/packsquash.exe"));
        this.resource_pack$pack_squash$config_path = config.read("resource-pack.pack-squash.config-path", value -> resolvePath(CollectingConfigReader.string(value)), resolvePath("./packsquash/config.toml"));
        this.resource_pack$protection$crash_tools$method_1 = config.getBoolean("resource-pack.protection.crash-tools.method-1", false);
        this.resource_pack$protection$crash_tools$method_2 = config.getBoolean("resource-pack.protection.crash-tools.method-2", false);
        this.resource_pack$protection$crash_tools$method_3 = config.getBoolean("resource-pack.protection.crash-tools.method-3", false);
        this.resource_pack$protection$crash_tools$method_4 = config.getBoolean("resource-pack.protection.crash-tools.method-4", false);
        this.resource_pack$protection$crash_tools$method_5 = config.getBoolean("resource-pack.protection.crash-tools.method-5", false);
        this.resource_pack$protection$crash_tools$method_6 = config.getBoolean("resource-pack.protection.crash-tools.method-6", false);
        this.resource_pack$protection$crash_tools$method_7 = config.getBoolean("resource-pack.protection.crash-tools.method-7", false);
        this.resource_pack$protection$crash_tools$method_8 = config.getBoolean("resource-pack.protection.crash-tools.method-8", false);
        this.resource_pack$protection$crash_tools$method_9 = config.getBoolean("resource-pack.protection.crash-tools.method-9", false);
        this.resource_pack$protection$obfuscation$enable = VersionHelper.PREMIUM && config.getBoolean("resource-pack.protection.obfuscation.enable", false);
        this.resource_pack$protection$obfuscation$seed = config.getLong("resource-pack.protection.obfuscation.seed", 0L);
        this.resource_pack$protection$fake_directory = config.getBoolean("resource-pack.protection.fake-directory", false);
        this.resource_pack$protection$escape_json = config.getBoolean("resource-pack.protection.escape-json", false);
        this.resource_pack$protection$break_texture = config.getBoolean("resource-pack.protection.break-texture", false);
        this.resource_pack$protection$incorrect_crc = config.getBoolean("resource-pack.protection.incorrect-crc", false);
        this.resource_pack$protection$fake_file_size = config.getBoolean("resource-pack.protection.fake-file-size", false);
        this.resource_pack$protection$obfuscation$namespace$amount = config.getInt("resource-pack.protection.obfuscation.namespace.amount", 32);
        this.resource_pack$protection$obfuscation$namespace$length = config.read("resource-pack.protection.obfuscation.namespace.length", NumberProviders::fromConfig, ConstantNumberProvider.constant(2));
        this.resource_pack$protection$obfuscation$overlay$length = config.read("resource-pack.protection.obfuscation.overlay.length", NumberProviders::fromConfig, ConstantNumberProvider.constant(4));
        this.resource_pack$protection$obfuscation$path$depth = config.read("resource-pack.protection.obfuscation.path.depth", NumberProviders::fromConfig, ConstantNumberProvider.constant(4));
        this.resource_pack$protection$obfuscation$path$length = config.read("resource-pack.protection.obfuscation.path.length", NumberProviders::fromConfig, ConstantNumberProvider.constant(2));
        this.resource_pack$protection$obfuscation$path$anti_unzip = config.getBoolean("resource-pack.protection.obfuscation.path.anti-unzip", false);
        this.resource_pack$protection$obfuscation$item_model$enable = config.getBoolean("resource-pack.protection.obfuscation.item-model.enable", false) && this.resource_pack$protection$obfuscation$enable;
        this.resource_pack$protection$obfuscation$item_model$use_cache = config.getBoolean("resource-pack.protection.obfuscation.item-model.use-cache", true);
        this.resource_pack$protection$obfuscation$path$block_source = config.getString("resource-pack.protection.obfuscation.path.block-source", "obf_block");
        this.resource_pack$protection$obfuscation$path$item_source = config.getString("resource-pack.protection.obfuscation.path.item-source", "obf_item");
        this.resource_pack$protection$obfuscation$atlas$images_per_canvas = config.getClampedInt("resource-pack.protection.obfuscation.atlas.images-per-canvas", 256, 0, Integer.MAX_VALUE);
        this.resource_pack$protection$obfuscation$atlas$prefix = config.getString("resource-pack.protection.obfuscation.atlas.prefix", "atlas");
        this.resource_pack$protection$obfuscation$bypass_textures = config.getStringList("resource-pack.protection.obfuscation.bypass-textures");
        this.resource_pack$protection$obfuscation$bypass_models = config.getStringList("resource-pack.protection.obfuscation.bypass-models");
        this.resource_pack$protection$obfuscation$bypass_sounds = config.getStringList("resource-pack.protection.obfuscation.bypass-sounds");
        this.resource_pack$protection$obfuscation$bypass_equipments = config.getStringList("resource-pack.protection.obfuscation.bypass-equipments");
        this.resource_pack$protection$obfuscation$bypass_item_models = config.getStringList("resource-pack.protection.obfuscation.bypass-item-models");
        this.resource_pack$optimization$cache_size = config.getClampedInt("resource-pack.optimization.cache-size", 64, 0, Integer.MAX_VALUE);
        this.resource_pack$optimization$texture$enable = config.getBoolean("resource-pack.optimization.texture.enable", true);
        this.resource_pack$optimization$texture$zopfli_iterations = config.getInt("resource-pack.optimization.texture.zopfli-iterations", 0);
        this.resource_pack$optimization$texture$exlude = config.getStringList("resource-pack.optimization.texture.exclude").stream().map(p -> {
            if (p.endsWith("/")) return p;
            if (!p.endsWith(".png")) return p + ".png";
            return p;
        }).collect(Collectors.toSet());
        this.resource_pack$optimization$json$enable = config.getBoolean("resource-pack.optimization.json.enable", true);
        this.resource_pack$optimization$json$exclude = config.getStringList("resource-pack.optimization.json.exclude").stream().map(p -> {
            if (p.endsWith("/")) return p;
            if (!p.endsWith(".json") && !p.endsWith(".mcmeta")) return p + ".json";
            return p;
        }).collect(Collectors.toSet());
        this.resource_pack$validation$fix_model_uv_out_of_bounds = config.getBoolean("resource-pack.validation.fix-model-uv-out-of-bounds", false);
        this.resource_pack$validation$fix_model_display_out_of_bounds = config.getBoolean("resource-pack.validation.fix-model-display-out-of-bounds", false);
        this.resource_pack$validation$fix_atlas = config.getBoolean("resource-pack.validation.fix-atlas", true);
        this.resource_pack$validation$fix_missing_texture = config.getBoolean("resource-pack.validation.fix-missing-texture", true);
        this.resource_pack$validation$fix_missing_particle_texture = config.getBoolean("resource-pack.validation.fix-missing-particle-texture", true);
        this.resource_pack$validation$fallback_models$fix_textures_format = config.getBoolean("resource-pack.validation.fallback-models.fix-textures-format", true);
        this.resource_pack$validation$fallback_models$fix_element_rotation_angle = config.getBoolean("resource-pack.validation.fallback-models.fix-element-rotation-angle", true);
        this.resource_pack$exclude_core_shaders = config.getBoolean("resource-pack.exclude-core-shaders", false);
        this.resource_pack$overlay_format = config.getString("resource-pack.overlay-format", "overlay_{version}");
        if (!this.resource_pack$overlay_format.contains("{version}")) {
            config.error("resource-pack.overlay-format", "resource_pack.invalid_overlay_format", this.resource_pack$overlay_format);
            this.resource_pack$overlay_format = "overlay_{version}";
        }
        this.resource_pack$duplicated_files_handler = config.getList("resource-pack.duplicated-files-handler", value -> ConditionalResolution.FACTORY.create(value.getAsSection()));

        // chunk
        this.chunk_system$compression_method = config.getInt("chunk-system.compression-method", 4, 1, CompressionMethod.METHOD_COUNT);
        this.chunk_system$storage_type = config.getEnum("chunk-system.storage-type", StorageType.class, StorageType.MCA);
        this.chunk_system$async_snapshot_save = config.getBoolean("chunk-system.async-snapshot-save", false);
        this.chunk_system$blacklisted_worlds = config.getPatterns("chunk-system.blacklisted-worlds");
        this.chunk_system$restore_vanilla_blocks_on_chunk_unload = config.getBoolean("chunk-system.restore-vanilla-blocks-on-chunk-unload", true);
        this.chunk_system$restore_custom_blocks_on_chunk_load = config.getBoolean("chunk-system.restore-custom-blocks-on-chunk-load", true);
        this.chunk_system$sync_custom_blocks_on_chunk_load = config.getBoolean("chunk-system.sync-custom-blocks-on-chunk-load", false);

        if (this.firstTime) {
            this.chunk_system$force_timed_cache = config.getBoolean("chunk-system.force-timed-cache", false);
            this.chunk_system$injection$target = config.getString("chunk-system.injection.target", "palette").equalsIgnoreCase("palette") || (VersionHelper.hasLeafPatch && !VersionHelper.isOrAbove1_21_11);
        }

        this.chunk_system$process_invalid_furniture$enable = config.getBoolean("chunk-system.process-invalid-furniture.enable", false);
        this.chunk_system$process_invalid_furniture$mapping = this.parseInvalidObjectMapping(config, "chunk-system.process-invalid-furniture");

        this.chunk_system$process_invalid_blocks$enable = config.getBoolean("chunk-system.process-invalid-blocks.enable", false);
        this.chunk_system$process_invalid_blocks$mapping = this.parseInvalidObjectMapping(config, "chunk-system.process-invalid-blocks");

        this.chunk_system$generation$feature = config.getBoolean("chunk-system.generation.feature", true);
        this.chunk_system$generation$carver = config.getBoolean("chunk-system.generation.carver", true);
        this.chunk_system$generation$noise = config.getBoolean("chunk-system.generation.noise", true);
        this.chunk_system$generation$structure = config.getBoolean("chunk-system.generation.structure", true);
        this.chunk_system$generation$surface = config.getBoolean("chunk-system.generation.surface", true);

        // attribute
        if (this.firstTime) {
            this.attribute$enable = config.getBoolean("attribute.enable", true);
        }
        this.attribute$health_scaling$enable = config.getBoolean("attribute.health-scaling.enable", false);
        this.attribute$health_scaling$threshold = config.getDouble("attribute.health-scaling.threshold", 20d);
        this.attribute$health_scaling$visual_max_health = config.getDouble("attribute.health-scaling.visual-max-health", 20d);

        // damage indicator
        this.damage_indicator$enable = config.getBoolean("damage-indicator.enable", false);
        this.damage_indicator$delay_one_tick = config.getBoolean("damage-indicator.delay-one-tick", false);
        this.damage_indicator$default_visibility = config.getEnum("damage-indicator.default-visibility", DamageVisibility.class, DamageVisibility.SELF);
        this.damage_indicator$disable_vanilla_particles = config.getBoolean("damage-indicator.disable-vanilla-particles", false);
        this.damage_indicator$schemes = LazyReference.untilNotNull(() -> parseDamageIndicatorSchemes(settings()));

        // furniture
        this.furniture$hide_base_entity = config.getBoolean("furniture.hide-base-entity", true);
        this.furniture$collision_entity_type = config.getEnum("furniture.collision-entity-type", ColliderType.class, ColliderType.INTERACTION);
        if (this.firstTime) {
            this.furniture$light_system = config.getBoolean("furniture.light-system.enable", true);
        }

        // equipment
        boolean generateShaders = config.getBoolean("equipment.3d.generate-core-shaders", true) && !this.resource_pack$exclude_core_shaders;
        boolean reducedDrawCalls = config.getBoolean("equipment.3d.reduced-draw-calls", true);
        boolean emfEtf = config.getBoolean("equipment.3d.emf-etf", true);
        boolean exportHelmetAsArmor = config.getBoolean("equipment.3d.export-helmet-as-armor", false);
        this.equipment$3d = new Equipment3DOptions(generateShaders, reducedDrawCalls, emfEtf, exportHelmetAsArmor);
        if (this.firstTime) {
            this.equipment$3d$lod$enable = config.getBoolean("equipment.3d.lod.enable", true);
        }
        this.equipment$3d$lod$distance = config.getDouble("equipment.3d.lod.distance", EquipmentFallback.DEFAULT_DISTANCE);
        this.equipment$sacrificed_vanilla_armor$type = config.getString("equipment.sacrificed-vanilla-armor.type", "chainmail").toLowerCase(Locale.ENGLISH);
        if (!AbstractPackManager.ALLOWED_VANILLA_EQUIPMENT.contains(this.equipment$sacrificed_vanilla_armor$type)) {
            config.error("equipment.sacrificed-vanilla-armor.type", "resource.equipment.invalid_sacrificed_armor", this.equipment$sacrificed_vanilla_armor$type);
            this.equipment$sacrificed_vanilla_armor$type = "chainmail";
        }

        this.equipment$sacrificed_vanilla_armor$asset_id = config.getKey("equipment.sacrificed-vanilla-armor.asset-id", "minecraft:chainmail");
        this.equipment$sacrificed_vanilla_armor$humanoid = config.getKey("equipment.sacrificed-vanilla-armor.humanoid", "minecraft:trims/entity/humanoid/chainmail");
        this.equipment$sacrificed_vanilla_armor$humanoid_leggings = config.getKey("equipment.sacrificed-vanilla-armor.humanoid-leggings", "minecraft:trims/entity/humanoid_leggings/chainmail");

        // item
        this.item$client_bound_model = config.getBoolean("item.client-bound-model", true) && VersionHelper.PREMIUM;
        this.item$non_italic_tag = config.getBoolean("item.non-italic-tag", false);
        this.item$update_triggers$attack = config.getBoolean("item.update-triggers.attack", false);
        this.item$update_triggers$click_in_inventory = config.getBoolean("item.update-triggers.click-in-inventory", false);
        this.item$update_triggers$drop = config.getBoolean("item.update-triggers.drop", false);
        this.item$update_triggers$pick_up = config.getBoolean("item.update-triggers.pick-up", false);
        this.item$update_triggers$join = config.getInt("item.update-triggers.join", -1);
        this.item$update_triggers$quit = config.getBoolean("item.update-triggers.quit", false);
        this.item$custom_model_data_starting_value$default = config.getInt("item.custom-model-data-starting-value.default", 10000);
        this.item$always_use_item_model = config.getBoolean("item.always-use-item-model", true) && VersionHelper.isOrAbove1_21_2;
        this.item$always_generate_model_overrides = config.getBoolean("item.always-generate-model-overrides", false);
        this.item$collect_legacy_custom_model_data = config.getBoolean("item.collect-legacy-custom-model-data", false);
        this.item$always_use_custom_model_data = this.item$always_generate_model_overrides || (config.getBoolean("item.always-use-custom-model-data", false) && VersionHelper.isOrAbove1_21_2);
        this.item$default_material = config.getKey("item.default-material", "nether_brick");
        this.item$default_drop_display$enable = config.getBoolean("item.default-drop-display.enable", false);
        this.item$default_drop_display$format = this.item$default_drop_display$enable ? config.getString("item.default-drop-display.format", "<arg:count>x <name>"): null;
        this.item$data_fixer_upper$enable = config.getBoolean("item.data-fixer-upper.enable", true);
        String fallbackVersion = config.getString("item.data-fixer-upper.fallback-version");
        if (fallbackVersion == null || fallbackVersion.isEmpty() || fallbackVersion.equalsIgnoreCase("server")) {
            this.item$data_fixer_upper$fallback_version = VersionHelper.WORLD_VERSION;
        } else {
            this.item$data_fixer_upper$fallback_version = config.read("item.data-fixer-upper.fallback-version", ConfigValue::getAsInt, VersionHelper.WORLD_VERSION);
        }
        this.item$custom_model_data_starting_value$overrides = config.getKeyIntMap("item.custom-model-data-starting-value.overrides");
        this.item$break_power = config.getKeyIntMap("item.break-power");

        // block
        this.block$sound_system$enable = config.getBoolean("block.sound-system.enable", true);
        this.block$sound_system$process_cancelled_events$step = config.getBoolean("block.sound-system.process-cancelled-events.step", true);
        this.block$sound_system$process_cancelled_events$break = config.getBoolean("block.sound-system.process-cancelled-events.break", true);
        this.block$sound_system$silent_sound_path = FileUtils.pathWithoutExtension(config.getString("block.sound-system.silent-sound-path", "internal/silence.ogg"));
        this.block$simplify_adventure_break_check = config.getBoolean("block.simplify-adventure-break-check", false);
        this.block$mining_prediction_interval = config.getInt("block.mining-prediction-interval", 0);
        this.block$simplify_adventure_place_check = config.getBoolean("block.simplify-adventure-place-check", false);
        this.block$predict_breaking = config.getBoolean("block.predict-breaking.enable", true);
        this.block$predict_breaking_interval = config.getClampedInt("block.predict-breaking.interval", 10, 1, Integer.MAX_VALUE);
        this.block$extended_interaction_range = config.getClampedDouble("block.predict-breaking.extended-interaction-range", 0.5, 0.0);
        this.block$light_system$async_update = config.getBoolean("block.light-system.async", true);
        this.block$light_system$enable = config.getBoolean("block.light-system.enable", true);
        if (this.firstTime) {
            this.block$correct_piston_movement_prediction = config.getBoolean("block.correct-piston-movement-prediction", true);
            this.block$deceive_bukkit_material$default = config.getKey("block.deceive-bukkit-material.default", "bricks");
            this.block$deceive_bukkit_material$overrides = new HashMap<>();
            for (Map.Entry<String, Object> entry : config.getSection("block.deceive-bukkit-material.overrides").entrySet()) {
                String path = "block.deceive-bukkit-material.overrides." + entry.getKey();
                config.attempt(path, () -> {
                    Key value = CollectingConfigReader.identifier(ConfigValue.of(path, entry.getValue()));
                    String[] range = entry.getKey().split("~", -1);
                    if (range.length > 2) {
                        throw new KnownResourceException("config.invalid_range", path, entry.getKey());
                    }
                    int min;
                    int max;
                    try {
                        min = Integer.parseInt(range[0]);
                        max = range.length == 2 ? Integer.parseInt(range[1]) : min;
                    } catch (NumberFormatException e) {
                        throw new KnownResourceException("config.invalid_range", path, entry.getKey());
                    }
                    if (min > max) {
                        throw new KnownResourceException("config.invalid_range", path, entry.getKey());
                    }
                    for (int i = min; ; i++) {
                        this.block$deceive_bukkit_material$overrides.put(i, value);
                        if (i == max) {
                            break;
                        }
                    }
                    return value;
                }, null);
            }
            this.block$inject_bukkit_material = config.getBoolean("block.inject-bukkit-material", false);
            this.block$serverside_blocks = config.getClampedInt("block.serverside-blocks", 2000, 0, 1_000_000);
        }

        // recipe
        this.recipe$enable = config.getBoolean("recipe.enable", true);
        this.recipe$force_sync_reload = config.getBoolean("recipe.force-sync-reload", false);
        this.recipe$reload_on_all = config.getBoolean("recipe.reload-on-all", true);
        this.recipe$disable_vanilla_recipes$all = config.getBoolean("recipe.disable-vanilla-recipes.all", false);
        this.recipe$disable_vanilla_recipes$list = new HashSet<>(config.getList("recipe.disable-vanilla-recipes.list", CollectingConfigReader::identifier));
        this.recipe$ingredient_sources = config.getStringList("recipe.ingredient-sources");
        this.recipe$unlock_on_ingredient_obtained = config.getBoolean("recipe.unlock-on-ingredient-obtained", true);
        this.recipe$unlock_on_join$all = config.getBoolean("recipe.unlock-on-join.all", false);
        this.recipe$unlock_on_join$list = new HashSet<>(config.getList("recipe.unlock-on-join.list", CollectingConfigReader::identifier));
        if (this.firstTime) {
            this.recipe$inject_block_entities = config.getBoolean("recipe.inject-block-entities", true);
        }

        // entity identity providers used by loot sources and other entity systems
        this.entity$id_sources = config.getStringList("entity.id-sources");
        if (this.firstTime) {
            this.entity$custom_entity$enable = config.getBoolean("entity.custom-entity.enable", true);
        }
        this.entity$tracking$enable = config.getBoolean("entity.tracking.enable", true);
        String trackingMode = config.getString("entity.tracking.mode", "whitelist");
        this.entity$tracking$whitelist = switch (trackingMode.toLowerCase(Locale.ROOT)) {
            case "whitelist" -> true;
            case "blacklist" -> false;
            default -> {
                config.error("entity.tracking.mode", ConfigConstants.PARSE_ENUM_FAILED, trackingMode, "whitelist, blacklist");
                yield true;
            }
        };
        this.entity$tracking$list = config.getList("entity.tracking.list", CollectingConfigReader::identifier).stream()
                .collect(Collectors.toUnmodifiableSet());

        // image
        this.image$illegal_characters_filter$anvil = config.getBoolean("image.illegal-characters-filter.anvil", true);
        this.image$illegal_characters_filter$book = config.getBoolean("image.illegal-characters-filter.book", true);
        this.image$illegal_characters_filter$chat = config.getBoolean("image.illegal-characters-filter.chat", true);
        this.image$illegal_characters_filter$command = config.getBoolean("image.illegal-characters-filter.command", true);
        this.image$illegal_characters_filter$sign = config.getBoolean("image.illegal-characters-filter.sign", true);

        this.image$shift = OffsetFont.read(config);
        if (this.image$shift.mode() == OffsetFont.Mode.MODERN && this.resource_pack$supported_version$min.isBelow(MinecraftVersion.V1_19)) {
            TranslationManager.warn("resource_pack.offset_space_version", this.resource_pack$supported_version$min.version());
        }
        this.image$codepoint_starting_value$default = config.getInt("image.codepoint-starting-value.default", 0);
        this.image$codepoint_starting_value$overrides = config.getKeyIntMap("image.codepoint-starting-value.overrides");

        if (this.firstTime) {
            this.network$disable_chat_report = config.getBoolean("network.disable-chat-report", false);
            this.network$performance_mode$item = config.getBoolean("network.performance-mode.item", true);
            this.network$performance_mode$entity = config.getBoolean("network.performance-mode.entity", true);
            this.network$performance_mode$text = config.getBoolean("network.performance-mode.text", true);
        }

        this.network$minimize_item_packets = config.getBoolean("network.minimize-item-packets", false);
        this.network$disable_item_operations = config.getBoolean("network.disable-item-operations", false);
        this.network$intercept_packets$system_chat = config.getBoolean("network.intercept-packets.system-chat", true);
        this.network$intercept_packets$tab_list = config.getBoolean("network.intercept-packets.tab-list", true);
        this.network$intercept_packets$actionbar = config.getBoolean("network.intercept-packets.actionbar", true);
        this.network$intercept_packets$title = config.getBoolean("network.intercept-packets.title", true);
        this.network$intercept_packets$bossbar = config.getBoolean("network.intercept-packets.bossbar", true);
        this.network$intercept_packets$container = config.getBoolean("network.intercept-packets.container", true);
        this.network$intercept_packets$team = config.getBoolean("network.intercept-packets.team", true);
        this.network$intercept_packets$scoreboard = config.getBoolean("network.intercept-packets.scoreboard", true);
        this.network$intercept_packets$entity_data = config.getBoolean("network.intercept-packets.entity-data", true);
        this.network$intercept_packets$player_info = config.getBoolean("network.intercept-packets.player-info", true);
        this.network$intercept_packets$set_score = config.getBoolean("network.intercept-packets.set-score", true);
        this.network$intercept_packets$item = config.getBoolean("network.intercept-packets.item", true);
        this.network$intercept_packets$advancement = config.getBoolean("network.intercept-packets.advancement", true);
        this.network$intercept_packets$player_chat = config.getBoolean("network.intercept-packets.player-chat", true);
        this.network$intercept_packets$combat_kill = config.getBoolean("network.intercept-packets.combat-kill", true);
        this.network$intercept_packets$dialog = config.getBoolean("network.intercept-packets.dialog", true);
        this.network$mod_channel$requires_permission = config.getBoolean("network.mod-channel.requires-permission", true);
        this.network$mod_channel$logging_permission_denied = config.getBoolean("network.mod-channel.logging-permission-denied", true);
        this.network$mod_channel$creative_tab_max_items_per_packet = config.getClampedInt("network.mod-channel.creative-tab-max-items-per-packet", 10, 1, Integer.MAX_VALUE);
        this.network$mod_channel$visual_block_states_max_per_packet = config.getClampedInt("network.mod-channel.visual-block-states-max-per-packet", 5000, 1, Integer.MAX_VALUE);
        if (this.firstTime) {
            this.network$item_crypto$enable = config.getBoolean("network.item-crypto.enable", false);
            if (this.network$item_crypto$enable) {
                String algorithm = config.getString("network.item-crypto.algorithm", "xor").toLowerCase(Locale.ROOT).replace('_', '-');
                String key = config.getString("network.item-crypto.key", "");
                if (key.isEmpty()) {
                    key = UUID.randomUUID().toString();
                }
                ItemCrypto.setAlgorithm(switch (algorithm) {
                    case "xor" -> new Xor(key);
                    case "aes-gcm" -> new AESGCM(key);
                    case "chacha20" -> new ChaCha20(key);
                    default -> {
                        config.error("network.item-crypto.algorithm", ConfigConstants.PARSE_ENUM_FAILED, algorithm, "xor, aes-gcm, chacha20");
                        yield null;
                    }
                });
            }
        }

        // emoji
        this.emoji$contexts$chat = config.getBoolean("emoji.contexts.chat", true);
        this.emoji$contexts$anvil = config.getBoolean("emoji.contexts.anvil", true);
        this.emoji$contexts$book = config.getBoolean("emoji.contexts.book", true);
        this.emoji$contexts$sign = config.getBoolean("emoji.contexts.sign", true);
        this.emoji$max_emojis_per_parse = config.getInt("emoji.max-emojis-per-parse", 32);

        // client optimization
        if (this.firstTime) {
            this.client_optimization$entity_culling$enable = VersionHelper.PREMIUM && config.getBoolean("client-optimization.entity-culling.enable", false);
            this.client_optimization$entity_culling$keep_invisible_hitboxes = config.getBoolean("client-optimization.entity-culling.keep-invisible-hitboxes", true);
            this.client_optimization$entity_culling$update_display_view_range = config.getBoolean("client-optimization.entity-culling.update-display-view-range", true);
        }
        this.client_optimization$entity_culling$view_distance = config.getInt("client-optimization.entity-culling.view-distance", 64);
        this.client_optimization$entity_culling$threads = config.getInt("client-optimization.entity-culling.threads", 1);
        this.client_optimization$entity_culling$check_interval = Math.max(1, config.getInt("client-optimization.entity-culling.check-interval", 1));
        this.client_optimization$entity_culling$ray_tracing = this.client_optimization$entity_culling$enable && config.getBoolean("client-optimization.entity-culling.ray-tracing", true);
        this.client_optimization$entity_culling$rate_limiting$enable = config.getBoolean("client-optimization.entity-culling.rate-limiting.enable", true);
        this.client_optimization$entity_culling$rate_limiting$bucket_size = config.getInt("client-optimization.entity-culling.rate-limiting.bucket-size", 300);
        this.client_optimization$entity_culling$rate_limiting$restore_per_tick = config.getInt("client-optimization.entity-culling.rate-limiting.restore-per-tick", 5);

        // bedrock support
        if (this.firstTime) {
            this.bedrock$enable = config.getBoolean("bedrock.enable", true) && VersionHelper.isOrAbove1_21_4;
        }
        this.bedrock$container$pocket_layout = config.getEnum("bedrock.container.pocket-layout", PocketContainerLayout.class, PocketContainerLayout.CLASSIC);
        this.bedrock$title$layer = config.getInt("bedrock.title.layer", 1);
        this.bedrock$title$use_java_layout = config.getBoolean("bedrock.title.use-java-layout", config.getBoolean("bedrock.title.force-java-layout", false));
        this.bedrock$tooltip$use_java_layout = config.getBoolean("bedrock.tooltip.use-java-layout", config.getBoolean("bedrock.ui.tooltip-style", false));
        this.bedrock$chat$use_java_layout = config.getBoolean("bedrock.chat.use-java-layout", false);
        this.bedrock$player_list$refresh_interval_ticks = Math.max(1, config.getInt("bedrock.player-list.refresh-interval-ticks", 1));
        this.bedrock$player_list$use_java_layout = config.getBoolean("bedrock.player-list.use-java-layout", false);
        this.bedrock$bossbar$use_java_layout = config.getBoolean("bedrock.bossbar.use-java-layout", true);
        this.bedrock$scoreboard = config.read("bedrock.scoreboard", value -> BedrockSidebarConfig.fromConfig(value.getAsSection(), config), BedrockSidebarConfig.DEFAULT);
        String[] BASE_ITEM = ConfigKeys.of("base_item");
        String[] ITEM_MODEL = ConfigKeys.of("item_model");
        this.bedrock$item$external = config.getList("bedrock.item.external", value -> {
            ConfigSection section = value.getAsSection();
            return new ExternalItemModel(section.getNonNullIdentifier(BASE_ITEM), section.getNonNullIdentifier(ITEM_MODEL));
        });
        this.bedrockEntities = config.read("bedrock.custom-entity", value -> BedrockEntitySettings.read(value.getAsSection()), BedrockEntitySettings.DEFAULT);
        this.bedrock$display_entity$max_shapes_per_entity = config.read("bedrock.display-entity.max-shapes-per-entity", Config::readPositiveInteger, 32);
        this.bedrock$display_entity$vanilla_items = Set.copyOf(config.getList("bedrock.display-entity.vanilla-items", CollectingConfigReader::identifier));
        this.bedrock$display_entity$vanilla_blocks = List.copyOf(config.getList("bedrock.display-entity.vanilla-blocks", ConfigValue::getAsString));
        this.bedrock$main_pack = this.readBedrockPack(config, "bedrock.main-pack", BedrockPackMetadata.MAIN);
        this.bedrock$shared_pack = this.readBedrockPack(config, "bedrock.shared-pack", BedrockPackMetadata.SHARED);
        this.bedrock$viewer_pack = this.readBedrockPack(config, "bedrock.viewer-pack", BedrockPackMetadata.VIEWER);
        this.bedrock$ui$convert_java_textures = config.getBoolean("bedrock.ui.convert-java-textures", false);
        this.bedrock$ui$integration$betterhud$enable = config.getBoolean("bedrock.ui.integration.betterhud.enable", false);
        this.bedrock$ui$integration$betterhud$rendered = "rendered".equalsIgnoreCase(config.getString("bedrock.ui.integration.betterhud.renderer", "direct"));
        this.bedrock$ui$integration$betterhud$refresh_interval_ticks = Math.max(1, config.getInt("bedrock.ui.integration.betterhud.refresh-interval-ticks", 2));
        this.bedrock$ui$integration$betterhud$static_gui_scale = config.read("bedrock.ui.integration.betterhud.static-gui-scale", Config::readPositiveInteger, 1);
        this.bedrock$font$exclude_fonts = Set.copyOf(config.getList("bedrock.font.exclude-fonts", CollectingConfigReader::identifier));
        this.bedrock$font$exclude_font_patterns = config.getPatterns("bedrock.font.exclude-font-patterns");
        this.bedrock$font$guiOnly = GuiGlyphSelector.read(config, "bedrock.font.gui-only-glyphs");
        this.bedrock$font$verticalOffsets = config.getKeyIntMap("bedrock.font.vertical-offsets");
        this.bedrock$texture_rescale = readTextureRescale(config);
        this.bedrock$flipbook = new BedrockFlipbookSettings(
                config.getInt("bedrock.flipbook.max-size", BedrockFlipbookSettings.DEFAULT.maxSize(), 1, Integer.MAX_VALUE),
                config.getEnum("bedrock.flipbook.on-oversize", BedrockFlipbookSettings.OnOversize.class, BedrockFlipbookSettings.DEFAULT.onOversize())
        );
        this.bedrock$item$max_variants = config.getInt("bedrock.item.max-variants", 1024, 1, Integer.MAX_VALUE);
        this.bedrock$item$player_heads$max_collected = config.getInt("bedrock.item.player-heads.max-collected", 512, 0, Integer.MAX_VALUE);
        this.bedrock$item$player_heads$decay_days = config.getInt("bedrock.item.player-heads.decay-days", 3, 1, Integer.MAX_VALUE);
        this.bedrock$item$player_heads$models = config.read("bedrock.item.player-heads.models", value -> Set.copyOf(config.getList(value, CollectingConfigReader::identifier)), DEFAULT_HEAD_MODELS);
        this.bedrock$item$player_heads$auto_collect = this.bedrock$enable && this.bedrock$item$player_heads$max_collected > 0 && config.getBoolean("bedrock.item.player-heads.auto-collect", false);
        this.bedrock$item$exclude_items = Set.copyOf(config.getList("bedrock.item.exclude-items", CollectingConfigReader::identifier));
        this.bedrock$item$exclude_item_patterns = config.getPatterns("bedrock.item.exclude-item-patterns");
        this.bedrock$item$icon_size = config.getInt("bedrock.item.icon-size", 64, 1, Integer.MAX_VALUE);
        this.bedrock$item$creative_inventory_packet$enable = config.getBoolean("bedrock.item.creative-inventory-packet.enable", true);
        this.bedrock$item$creative_inventory_packet$async = config.getBoolean("bedrock.item.creative-inventory-packet.async", true);
        this.displayDye = config.read("bedrock.display-entity", value -> BedrockEntityDye.readDisplay(value.getAsSection(), false), new BedrockEntityDye(10, List.of()));
        LinkedHashMap<Key, BedrockEntityDye> displayOverrides = new LinkedHashMap<>();
        for (Map.Entry<List<Key>, BedrockEntityDye> override : config.getList("bedrock.display-entity.overrides", value -> {
            ConfigSection section = value.getAsSection();
            List<Key> models = section.getNonNullValue(ITEM_MODEL, ConfigConstants.ARGUMENT_IDENTIFIER, model -> model.getAsNonEmptyList(ConfigValue::getAsIdentifier));
            return Map.entry(models, BedrockEntityDye.readDisplay(section, true));
        })) {
            for (Key model : override.getKey()) {
                displayOverrides.putLast(model, override.getValue());
            }
        }
        this.displayDyeOverrides = Collections.unmodifiableMap(displayOverrides);
        this.bedrock$additional_identification$name_prefix = config.getString("bedrock.additional-identification.name-prefix", "");
        this.bedrock$additional_identification$floodgate_uuid = config.getBoolean("bedrock.additional-identification.floodgate-uuid", false);
        this.bedrock$additional_identification$geyser_brand = config.getBoolean("bedrock.additional-identification.geyser-brand", true);

        this.firstTime = false;
        this.reportErrors(errors);
    }

    static BedrockTextureRescaleSettings readTextureRescale(CollectingConfigReader config) {
        Map<Integer, Integer> rules = config.read("bedrock.texture-rescale.rules", Config::readTextureRescaleRules, BedrockTextureRescaleSettings.DEFAULT_RULES);
        return new BedrockTextureRescaleSettings(rules, config.getStringList("bedrock.texture-rescale.exclude"));
    }

    private static Map<Integer, Integer> readTextureRescaleRules(ConfigValue value) {
        Map<Integer, Integer> rules = new HashMap<>();
        for (Map.Entry<?, ?> entry : value.getAsMap().entrySet()) {
            String path = value.path() + "." + entry.getKey();
            int threshold = readPositiveInteger(ConfigValue.of(path, entry.getKey()));
            int target = readPositiveInteger(ConfigValue.of(path, entry.getValue()));
            rules.put(threshold, target);
        }
        return rules;
    }

    private static int readPositiveInteger(ConfigValue value) {
        double number = value.getAsDouble(1, Integer.MAX_VALUE);
        if (number != (int) number || value.value() instanceof Boolean) {
            throw new KnownResourceException(ConfigConstants.PARSE_INT_FAILED, value.path(), value.getAsString());
        }
        return (int) number;
    }

    private BedrockPack readBedrockPack(CollectingConfigReader config, String section, BedrockPackMetadata defaults) {
        String name = config.getString(section + ".name", defaults.name());
        String description = config.getString(section + ".description", defaults.description());
        Path icon = config.read(section + ".icon", value -> {
            String path = CollectingConfigReader.string(value);
            return path.isBlank() ? null : this.resolvePath(path);
        }, null);
        return new BedrockPack(new BedrockPackMetadata(name, description), icon);
    }

    private Map<String, String> parseInvalidObjectMapping(CollectingConfigReader config, String path) {
        Map<String, String> result = new LinkedHashMap<>();
        config.getList(path + ".remove", value -> {
            String key = CollectingConfigReader.string(value);
            if (result.putIfAbsent(key, "") != null) {
                config.error(value.path(), "config.duplicate_key", key);
            }
            return key;
        });
        for (Map.Entry<String, Object> entry : config.getSection(path + ".convert").entrySet()) {
            String entryPath = path + ".convert." + entry.getKey();
            String value = config.attempt(entryPath, () -> CollectingConfigReader.string(ConfigValue.of(entryPath, entry.getValue())), null);
            if (value != null && result.putIfAbsent(entry.getKey(), value) != null) {
                config.error(entryPath, "config.duplicate_key", entry.getKey());
            }
        }
        return Map.copyOf(result);
    }

    private void reportErrors(List<ResourceException> errors) {
        if (errors.isEmpty()) {
            return;
        }
        TranslationManager.warn("resource.errors_detected", this.configFilePath.toString(), Integer.toString(errors.size()));
        for (int i = 0; i < errors.size(); i++) {
            ResourceException error = errors.get(i);
            if (error instanceof KnownResourceException) {
                TranslationManager.warn("resource.errors_detail", Integer.toString(i + 1), error.node(), error.getLocalizedMessage());
            } else {
                this.plugin.logger().error(TranslationManager.message("resource.errors_detail", Integer.toString(i + 1), error.node(), TranslationManager.message("resource.unknown_error")), error.getCause());
            }
        }
    }

    private static MinecraftVersion getVersion(ConfigValue value) {
        String version = CollectingConfigReader.string(value);
        try {
            return getVersion(version);
        } catch (IllegalArgumentException e) {
            throw new KnownResourceException("config.invalid_version", value.path(), version);
        }
    }

    private static MinecraftVersion getVersion(String version) {
        if (version.equalsIgnoreCase("latest") || version.equalsIgnoreCase("latest_version")) {
            return MinecraftVersion.byName(PluginProperties.getValue("latest-version"));
        }
        if (version.equalsIgnoreCase("server") || version.equalsIgnoreCase("server_version")) {
            return VersionHelper.MINECRAFT_VERSION;
        }
        return MinecraftVersion.byName(version);
    }

    public static Locale forcedLocale() {
        return instance.forcedLocale;
    }

    public static String configVersion() {
        return instance.configVersion;
    }

    public static boolean delayConfigurationLoad() {
        return instance.misc$delayConfigurationLoad;
    }

    public static boolean injectPacketEvents() {
        return instance.misc$inject_packet_vents;
    }

    public static boolean enableJsScripting() {
        return instance.scripting$js$enable;
    }

    public static String jsEngine() {
        return instance.scripting$js$engine;
    }

    public static boolean jsNashornCompat() {
        return instance.scripting$js$nashorn_compat;
    }

    public static boolean jsStrictMode() {
        return instance.scripting$js$strict;
    }

    public static boolean hookAxiomPaper() {
        return instance.misc$hook_axiom_paper;
    }

    public static boolean debugCommon() {
        return instance.debug$common;
    }

    public static boolean debugPacket() {
        return instance.debug$packet;
    }

    public static boolean debugItem() {
        return instance.debug$item;
    }

    public static boolean debugBlock() {
        return instance.debug$block;
    }

    public static boolean debugEntityCulling() {
        return instance.debug$entity_culling;
    }

    public static boolean debugFurniture() {
        return instance.debug$furniture;
    }

    public static boolean debugChunk() {
        return instance.debug$chunk;
    }

    public static boolean debugResourcePack() {
        return instance.debug$resource_pack;
    }

    public static boolean debugPrintStackTrace() {
        return instance.debug$print_stack_trace;
    }

    public static boolean checkUpdate() {
        return instance.checkUpdate;
    }

    public static boolean metrics() {
        return instance.metrics;
    }

    public static int serverSideBlocks() {
        return instance.block$serverside_blocks;
    }

    public static boolean injectBukkitMaterial() {
        return instance.block$inject_bukkit_material;
    }

    public static void setInjectBukkitMaterial(boolean injectBukkitMaterial) {
        instance.block$inject_bukkit_material = injectBukkitMaterial;
    }

    public static boolean alwaysUseItemModel() {
        return instance.item$always_use_item_model;
    }

    public static boolean alwaysUseCustomModelData() {
        return instance.item$always_use_custom_model_data;
    }

    public static boolean alwaysGenerateModelOverrides() {
        return instance.item$always_generate_model_overrides;
    }

    public static boolean collectLegacyCustomModelData() {
        return instance.item$collect_legacy_custom_model_data;
    }

    public static boolean filterConfigurationPhaseDisconnect() {
        return instance.misc$filterConfigurationPhaseDisconnect;
    }

    public static boolean resourcePack$overrideUniform() {
        return instance.resource_pack$override_uniform_font;
    }

    public static int maxNoteBlockChainUpdate() {
        return 64;
    }

    public static int maxEmojisPerParse() {
        return instance.emoji$max_emojis_per_parse;
    }

    public static boolean handleInvalidFurniture() {
        return instance.chunk_system$process_invalid_furniture$enable;
    }

    public static boolean handleInvalidBlock() {
        return instance.chunk_system$process_invalid_blocks$enable;
    }

    public static Map<String, String> furnitureMappings() {
        return instance.chunk_system$process_invalid_furniture$mapping;
    }

    public static Map<String, String> blockMappings() {
        return instance.chunk_system$process_invalid_blocks$mapping;
    }

    public static boolean enableBlockLightSystem() {
        return instance.block$light_system$enable;
    }

    public static MinecraftVersion packMinVersion() {
        return instance.resource_pack$supported_version$min;
    }

    public static MinecraftVersion packMaxVersion() {
        return instance.resource_pack$supported_version$max;
    }

    public static boolean enableSoundSystem() {
        return instance.block$sound_system$enable;
    }

    public static boolean processCancelledStep() {
        return instance.block$sound_system$process_cancelled_events$step;
    }

    public static boolean processCancelledBreak() {
        return instance.block$sound_system$process_cancelled_events$break;
    }

    public static String silentSoundPath() {
        return instance.block$sound_system$silent_sound_path;
    }

    public static boolean simplifyAdventureBreakCheck() {
        return instance.block$simplify_adventure_break_check;
    }

    public static int miningPredictionInterval() {
        return instance.block$mining_prediction_interval;
    }

    public static boolean correctPistonMovementPrediction() {
        return instance.block$correct_piston_movement_prediction;
    }

    public static boolean simplifyAdventurePlaceCheck() {
        return instance.block$simplify_adventure_place_check;
    }

    public static boolean enableRecipeSystem() {
        return instance.recipe$enable;
    }

    public static boolean forceSyncRecipeReload() {
        return instance.recipe$force_sync_reload;
    }

    public static boolean reloadRecipesOnAll() {
        return instance.recipe$reload_on_all;
    }

    public static boolean disableAllVanillaRecipes() {
        return instance.recipe$disable_vanilla_recipes$all;
    }

    public static Set<Key> disabledVanillaRecipes() {
        return instance.recipe$disable_vanilla_recipes$list;
    }

    public static boolean restoreVanillaBlocks() {
        return instance.chunk_system$restore_vanilla_blocks_on_chunk_unload && instance.chunk_system$restore_custom_blocks_on_chunk_load;
    }

    public static boolean restoreCustomBlocks() {
        return instance.chunk_system$restore_custom_blocks_on_chunk_load;
    }

    public static boolean syncCustomBlocks() {
        return instance.chunk_system$sync_custom_blocks_on_chunk_load;
    }

    public static List<String> foldersToMerge() {
        return instance.resource_pack$merge_external_folders;
    }

    public static List<String> zipsToMerge() {
        return instance.resource_pack$merge_external_zips;
    }

    public static boolean isFileExcluded(Path root, Path file) {
        if (instance.resource_pack$exclude_files.isEmpty()) {
            return false;
        }
        return isFileExcluded(CharacterUtils.replaceBackslashWithSlash(root.relativize(file).toString()));
    }

    public static boolean isFileExcluded(String relativePath) {
        List<Pattern> patterns = instance.resource_pack$exclude_files;
        for (int i = 0; i < patterns.size(); i++) {
            if (patterns.get(i).matcher(relativePath).matches()) {
                return true;
            }
        }
        return false;
    }

    public static Set<String> excludeFileExtensions() {
        return instance.resource_pack$exclude_file_extensions;
    }

    public static boolean followResourcePackLinks() {
        return instance.resource_pack$follow_symbolic_links;
    }

    public static boolean cacheResourceFiles() {
        return instance.resource_pack$cache_resource_files;
    }

    public static boolean kickOnDeclined() {
        return instance.resource_pack$delivery$kick_if_declined;
    }

    public static boolean kickOnFailedApply() {
        return instance.resource_pack$delivery$kick_if_failed_to_apply;
    }

    public static Component resourcePackPrompt() {
        return instance.resource_pack$delivery$prompt;
    }

    public static boolean sendPackOnJoin() {
        return instance.resource_pack$delivery$send_on_join;
    }

    public static boolean strictPlayerUuidValidation() {
        return instance.resource_pack$delivery$strict_player_uuid_validation;
    }

    public static List<ConditionalResolution> resolutions() {
        return instance.resource_pack$duplicated_files_handler;
    }

    public static boolean crashTool1() {
        return instance.resource_pack$protection$crash_tools$method_1;
    }

    public static boolean crashTool2() {
        return instance.resource_pack$protection$crash_tools$method_2;
    }

    public static boolean crashTool3() {
        return instance.resource_pack$protection$crash_tools$method_3;
    }

    public static boolean crashTool4() {
        return instance.resource_pack$protection$crash_tools$method_4;
    }

    public static boolean crashTool5() {
        return instance.resource_pack$protection$crash_tools$method_5;
    }

    public static boolean crashTool6() {
        return instance.resource_pack$protection$crash_tools$method_6;
    }

    public static boolean crashTool7() {
        return instance.resource_pack$protection$crash_tools$method_7;
    }

    public static boolean crashTool8() {
        return instance.resource_pack$protection$crash_tools$method_8;
    }

    public static boolean crashTool9() {
        return instance.resource_pack$protection$crash_tools$method_9;
    }

    public static boolean enableObfuscation() {
        return instance.resource_pack$protection$obfuscation$enable;
    }

    public static long obfuscationSeed() {
        return instance.resource_pack$protection$obfuscation$seed;
    }

    public static boolean createFakeDirectory() {
        return instance.resource_pack$protection$fake_directory;
    }

    public static boolean escapeJson() {
        return instance.resource_pack$protection$escape_json;
    }

    public static boolean breakTexture() {
        return instance.resource_pack$protection$break_texture;
    }

    public static NumberProvider namespaceLength() {
        return instance.resource_pack$protection$obfuscation$namespace$length;
    }

    public static int namespaceAmount() {
        return instance.resource_pack$protection$obfuscation$namespace$amount;
    }

    public static String blockAtlasSource() {
        return instance.resource_pack$protection$obfuscation$path$block_source;
    }

    public static String itemAtlasSource() {
        return instance.resource_pack$protection$obfuscation$path$item_source;
    }

    public static NumberProvider pathDepth() {
        return instance.resource_pack$protection$obfuscation$path$depth;
    }

    public static NumberProvider pathLength() {
        return instance.resource_pack$protection$obfuscation$path$length;
    }

    public static boolean obfuscateItemModel() {
        return instance.resource_pack$protection$obfuscation$item_model$enable;
    }

    public static boolean obfuscateItemModelUseCache() {
        return instance.resource_pack$protection$obfuscation$item_model$use_cache;
    }

    public static NumberProvider overlayLength() {
        return instance.resource_pack$protection$obfuscation$overlay$length;
    }

    public static boolean antiUnzip() {
        return instance.resource_pack$protection$obfuscation$path$anti_unzip;
    }

    public static boolean incorrectCrc() {
        return instance.resource_pack$protection$incorrect_crc;
    }

    public static boolean fakeFileSize() {
        return instance.resource_pack$protection$fake_file_size;
    }

    public static int imagesPerCanvas() {
        return instance.resource_pack$protection$obfuscation$atlas$images_per_canvas;
    }

    public static String imageCanvasPrefix() {
        return instance.resource_pack$protection$obfuscation$atlas$prefix;
    }

    public static List<String> bypassTextures() {
        return instance.resource_pack$protection$obfuscation$bypass_textures;
    }

    public static List<String> bypassModels() {
        return instance.resource_pack$protection$obfuscation$bypass_models;
    }

    public static List<String> bypassSounds() {
        return instance.resource_pack$protection$obfuscation$bypass_sounds;
    }

    public static List<String> bypassEquipments() {
        return instance.resource_pack$protection$obfuscation$bypass_equipments;
    }

    public static List<String> bypassItemModels() {
        return instance.resource_pack$protection$obfuscation$bypass_item_models;
    }

    public static Key deceiveBukkitMaterial(int id) {
        return instance.block$deceive_bukkit_material$overrides.getOrDefault(id, instance.block$inject_bukkit_material ? null : instance.block$deceive_bukkit_material$default);
    }

    public static boolean generateModAssets() {
        return instance.resource_pack$generate_mod_assets;
    }

    public static boolean removeTintedLeavesParticle() {
        return instance.resource_pack$remove_tinted_leaves_particle;
    }

    public static boolean filterChat() {
        return instance.image$illegal_characters_filter$chat;
    }

    public static boolean filterAnvil() {
        return instance.image$illegal_characters_filter$anvil;
    }

    public static boolean filterCommand() {
        return instance.image$illegal_characters_filter$command;
    }

    public static boolean filterBook() {
        return instance.image$illegal_characters_filter$book;
    }

    public static boolean filterSign() {
        return instance.image$illegal_characters_filter$sign;
    }

    public static boolean hideBaseEntity() {
        return instance.furniture$hide_base_entity;
    }

    public static int customModelDataStartingValue(Key material) {
        if (instance.item$custom_model_data_starting_value$overrides.containsKey(material)) {
            return instance.item$custom_model_data_starting_value$overrides.get(material);
        }
        return instance.item$custom_model_data_starting_value$default;
    }

    public static Map<Key, Integer> itemBreakPowerOverrides() {
        return instance.item$break_power;
    }

    public static OffsetFont offsetFont() {
        return instance.image$shift;
    }

    public static int codepointStartingValue(Key font) {
        if (instance.image$codepoint_starting_value$overrides.containsKey(font)) {
            return instance.image$codepoint_starting_value$overrides.get(font);
        }
        return instance.image$codepoint_starting_value$default;
    }

    public static int compressionMethod() {
        int id = instance.chunk_system$compression_method;
        if (id <= 0 || id > CompressionMethod.METHOD_COUNT) {
            id = 4;
        }
        return id;
    }

    public static StorageType chunkStorageType() {
        return instance.chunk_system$storage_type;
    }

    public static boolean forceTimedChunkCache() {
        return instance.chunk_system$force_timed_cache;
    }

    public static boolean asyncSnapshotSave() {
        return instance.chunk_system$async_snapshot_save;
    }

    public static boolean isBlacklistedWorld(String world) {
        for (Pattern pattern : instance.chunk_system$blacklisted_worlds) {
            if (pattern.matcher(world).matches()) {
                return true;
            }
        }
        return false;
    }

    public static boolean disableChatReport() {
        return instance.network$disable_chat_report;
    }

    public static boolean modChannelRequiresPermission() {
        return instance.network$mod_channel$requires_permission;
    }

    public static boolean modChannelLoggingPermissionDenied() {
        return instance.network$mod_channel$logging_permission_denied;
    }

    public static int modChannelCreativeTabMaxItemsPerPacket() {
        return instance.network$mod_channel$creative_tab_max_items_per_packet;
    }

    public static int modChannelVisualBlockStatesMaxPerPacket() {
        return instance.network$mod_channel$visual_block_states_max_per_packet;
    }

    public static boolean enableItemCrypto() {
        return instance.network$item_crypto$enable;
    }

    public static boolean disableItemOperations() {
        return instance.network$disable_item_operations;
    }

    public static boolean minimizeItems() {
        return instance.network$minimize_item_packets;
    }

    public static boolean nettyPerformanceModeItem() {
        return instance.network$performance_mode$item;
    }

    public static boolean nettyPerformanceModeEntity() {
        return instance.network$performance_mode$entity;
    }

    public static boolean nettyPerformanceModeText() {
        return instance.network$performance_mode$text;
    }

    public static boolean interceptSystemChat() {
        return instance.network$intercept_packets$system_chat;
    }

    public static boolean interceptTabList() {
        return instance.network$intercept_packets$tab_list;
    }

    public static boolean interceptActionBar() {
        return instance.network$intercept_packets$actionbar;
    }

    public static boolean interceptTitle() {
        return instance.network$intercept_packets$title;
    }

    public static boolean interceptBossBar() {
        return instance.network$intercept_packets$bossbar;
    }

    public static boolean interceptContainer() {
        return instance.network$intercept_packets$container;
    }

    public static boolean interceptTeam() {
        return instance.network$intercept_packets$team;
    }

    public static boolean interceptEntityData() {
        return instance.network$intercept_packets$entity_data;
    }

    public static boolean interceptScoreboard() {
        return instance.network$intercept_packets$scoreboard;
    }

    public static boolean interceptPlayerInfo() {
        return instance.network$intercept_packets$player_info;
    }

    public static boolean interceptSetScore() {
        return instance.network$intercept_packets$set_score;
    }

    public static boolean interceptItem() {
        return instance.network$intercept_packets$item;
    }

    public static boolean interceptAdvancement() {
        return instance.network$intercept_packets$advancement;
    }

    public static boolean interceptPlayerChat() {
        return instance.network$intercept_packets$player_chat;
    }

    public static boolean interceptCombatKill() {
        return instance.network$intercept_packets$combat_kill;
    }

    public static boolean interceptDialog() {
        return instance.network$intercept_packets$dialog;
    }

    public static boolean predictBreaking() {
        return instance.block$predict_breaking;
    }

    public static int predictBreakingInterval() {
        return instance.block$predict_breaking_interval;
    }

    public static double extendedInteractionRange() {
        return instance.block$extended_interaction_range;
    }

    public static boolean allowEmojiSign() {
        return instance.emoji$contexts$sign;
    }

    public static boolean allowEmojiChat() {
        return instance.emoji$contexts$chat;
    }

    public static boolean allowEmojiAnvil() {
        return instance.emoji$contexts$anvil;
    }

    public static boolean allowEmojiBook() {
        return instance.emoji$contexts$book;
    }

    public static ColliderType colliderType() {
        return instance.furniture$collision_entity_type;
    }

    public static boolean enableFurnitureLightSystem() {
        return instance.furniture$light_system;
    }

    public static boolean addNonItalicTag() {
        return instance.item$non_italic_tag;
    }

    public static boolean injectPaletteOrSection() {
        return instance.chunk_system$injection$target;
    }

    public static boolean fixModelUvOutOfBounds() {
        return instance.resource_pack$validation$fix_model_uv_out_of_bounds;
    }

    public static boolean fixModelDisplayOutOfBounds() {
        return instance.resource_pack$validation$fix_model_display_out_of_bounds;
    }

    public static boolean fixTextureAtlas() {
        return instance.resource_pack$validation$fix_atlas;
    }

    public static boolean fixMissingTexture() {
        return instance.resource_pack$validation$fix_missing_texture;
    }

    public static boolean fixMissingParticleTexture() {
        return instance.resource_pack$validation$fix_missing_particle_texture;
    }

    public static boolean fixTexturesFormat() {
        return instance.resource_pack$validation$fallback_models$fix_textures_format;
    }

    public static boolean fixRotationAngle() {
        return instance.resource_pack$validation$fallback_models$fix_element_rotation_angle;
    }

    public static boolean excludeShaders() {
        return instance.resource_pack$exclude_core_shaders;
    }

    public static String createOverlayFolderName(String version) {
        return instance.resource_pack$overlay_format.replace("{version}", version);
    }

    public static Key sacrificedAssetId() {
        return instance.equipment$sacrificed_vanilla_armor$asset_id;
    }

    public static Key sacrificedHumanoid() {
        return instance.equipment$sacrificed_vanilla_armor$humanoid;
    }

    public static Key sacrificedHumanoidLeggings() {
        return instance.equipment$sacrificed_vanilla_armor$humanoid_leggings;
    }

    public static String packDescription() {
        return instance.resource_pack$description;
    }

    private enum PocketContainerLayout {
        CLASSIC, NATIVE
    }

    public static boolean bedrockPocketClassicMenus() {
        return instance.bedrock$container$pocket_layout == PocketContainerLayout.CLASSIC;
    }

    public static int bedrockTitleLayer() {
        return instance.bedrock$title$layer;
    }

    public static boolean bedrockTitleUseJavaLayout() {
        return instance.bedrock$title$use_java_layout;
    }

    public static boolean bedrockChatUseJavaLayout() {
        return instance.bedrock$chat$use_java_layout;
    }

    public static BedrockSidebarConfig bedrockScoreboard() {
        return instance.bedrock$scoreboard;
    }

    public static int bedrockPlayerListRefreshIntervalTicks() {
        return instance.bedrock$player_list$refresh_interval_ticks;
    }

    public static boolean bedrockPlayerListUseJavaLayout() {
        return instance.bedrock$player_list$use_java_layout;
    }

    public static boolean bedrockBossBarUseJavaLayout() {
        return instance.bedrock$bossbar$use_java_layout;
    }

    public static boolean bedrockBetterHudEnabled() {
        return instance.bedrock$enable && instance.bedrock$ui$integration$betterhud$enable;
    }

    public static boolean bedrockBetterHudRendered() {
        return instance.bedrock$ui$integration$betterhud$rendered;
    }

    public static int bedrockBetterHudRefreshIntervalTicks() {
        return instance.bedrock$ui$integration$betterhud$refresh_interval_ticks;
    }

    public static int bedrockBetterHudStaticGuiScale() {
        return instance.bedrock$ui$integration$betterhud$static_gui_scale;
    }

    public record BedrockPack(BedrockPackMetadata metadata, @Nullable Path icon) {
    }

    public static BedrockPack bedrockMainPack() {
        return instance.bedrock$main_pack;
    }

    public static BedrockPack bedrockSharedPack() {
        return instance.bedrock$shared_pack;
    }

    public static BedrockPack bedrockViewerPack() {
        return instance.bedrock$viewer_pack;
    }

    public static boolean bedrockConvertVanillaUiTextures() {
        return instance.bedrock$ui$convert_java_textures;
    }

    public static boolean bedrockTooltipUseJavaLayout() {
        return instance.bedrock$tooltip$use_java_layout;
    }

    public static List<Pattern> bedrockExcludedFonts() {
        if (instance.bedrock$font$exclude_fonts.isEmpty()) {
            return instance.bedrock$font$exclude_font_patterns;
        }
        List<Pattern> all = new ArrayList<>(instance.bedrock$font$exclude_font_patterns);
        for (Key id : instance.bedrock$font$exclude_fonts) {
            all.add(Pattern.compile(id.asString(), Pattern.LITERAL));
        }
        return List.copyOf(all);
    }

    @Nullable
    public static Predicate<Key> createBedrockFontExclusionFilter() {
        return KeyMatcher.create(instance.bedrock$font$exclude_fonts, instance.bedrock$font$exclude_font_patterns);
    }

    public static Map<Key, List<GuiGlyphSelector>> bedrockGuiOnlyGlyphs() {
        return instance.bedrock$font$guiOnly;
    }

    public static Map<Key, Integer> bedrockFontVerticalOffsets() {
        return instance.bedrock$font$verticalOffsets;
    }

    public static BedrockTextureRescaleSettings bedrockTextureRescale() {
        return instance.bedrock$texture_rescale;
    }

    public static BedrockFlipbookSettings bedrockFlipbook() {
        return instance.bedrock$flipbook;
    }

    public static int bedrockItemMaxVariants() {
        return instance.bedrock$item$max_variants;
    }

    public static boolean bedrockPlayerHeadAutoCollect() {
        return instance.bedrock$item$player_heads$auto_collect;
    }

    public static Set<Key> bedrockPlayerHeadModels() {
        return instance.bedrock$item$player_heads$models;
    }

    public static int bedrockPlayerHeadMaxCollected() {
        return instance.bedrock$item$player_heads$max_collected;
    }

    public static int bedrockPlayerHeadDecayDays() {
        return instance.bedrock$item$player_heads$decay_days;
    }

    @Nullable
    public static Predicate<Key> createBedrockItemExclusionFilter() {
        return KeyMatcher.create(instance.bedrock$item$exclude_items, instance.bedrock$item$exclude_item_patterns);
    }

    public static int bedrockItemIconSize() {
        return instance.bedrock$item$icon_size;
    }

    public static boolean bedrockCreativeInventoryPacketEnabled() {
        return instance.bedrock$item$creative_inventory_packet$enable;
    }

    public static boolean bedrockAsyncCreativePacketBuild() {
        return instance.bedrock$item$creative_inventory_packet$async;
    }

    public static int bedrockDisplayMaxShapesPerEntity() {
        return instance.bedrock$display_entity$max_shapes_per_entity;
    }

    public static BedrockEntityDye bedrockDisplayDye() {
        return instance.displayDye;
    }

    public static Map<Key, BedrockEntityDye> bedrockDisplayDyeOverrides() {
        return instance.displayDyeOverrides;
    }

    public static String sacrificedVanillaArmorType() {
        return instance.equipment$sacrificed_vanilla_armor$type;
    }

    public static boolean globalClientboundModel() {
        return instance.item$client_bound_model;
    }

    public static List<String> recipeIngredientSources() {
        return instance.recipe$ingredient_sources;
    }

    public static boolean recipeInjectBlockEntities() {
        return instance.recipe$inject_block_entities;
    }

    public static List<String> entityIdSources() {
        return instance.entity$id_sources;
    }

    public static boolean enableCustomEntities() {
        return instance.entity$custom_entity$enable;
    }

    public static boolean enableEntityTracking() {
        return instance.entity$tracking$enable;
    }

    public static boolean shouldTrackEntity(Key entity) {
        boolean listed = instance.entity$tracking$list.contains(entity);
        return instance.entity$tracking$whitelist == listed;
    }

    public static boolean unlockOnIngredientObtained() {
        return instance.recipe$unlock_on_ingredient_obtained;
    }

    public static boolean unlockAllRecipesOnJoin() {
        return instance.recipe$unlock_on_join$all;
    }

    public static Set<Key> unlockRecipesOnJoinList() {
        return instance.recipe$unlock_on_join$list;
    }

    public static boolean triggerUpdateAttack() {
        return instance.item$update_triggers$attack;
    }

    public static boolean triggerUpdateClick() {
        return instance.item$update_triggers$click_in_inventory;
    }

    public static boolean triggerUpdatePickUp() {
        return instance.item$update_triggers$pick_up;
    }

    public static boolean triggerUpdateDrop() {
        return instance.item$update_triggers$drop;
    }

    public static int triggerUpdateJoin() {
        return instance.item$update_triggers$join;
    }

    public static boolean triggerUpdateQuit() {
        return instance.item$update_triggers$quit;
    }

    public static boolean asyncLightUpdate() {
        return instance.block$light_system$async_update;
    }

    public static Key defaultMaterial() {
        return instance.item$default_material;
    }

    /**
     * Returns the first ZIP output path in resource pack workflow configuration order.
     * Absolute paths are used directly; relative paths are resolved against the plugin data folder.
     * The returned path is absolute and normalized.
     *
     * @throws IllegalStateException if no workflow contains a ZIP output step
     * @deprecated Resource pack workflows can have multiple output paths, so there is no
     * single resource pack path. Use the output path of the intended workflow instead.
     */
    @Deprecated
    public static Path resourcePackPath() {
        Object value = YamlUtils.reader(instance.settings()).getValue("resource-pack.workflows");
        ConfigSection workflows = ConfigSection.of("resource-pack.workflows", value == null ? Map.of() : value);
        for (String name : workflows.keySet()) {
            ConfigSection workflow = Objects.requireNonNull(workflows.getValue(name)).getAsSection();
            for (ConfigSection step : workflow.getList("steps", entry -> entry.value() instanceof String
                    ? ConfigSection.of(entry.path(), Map.of("type", entry.getAsString())) : entry.getAsSection())) {
                if (Key.ce(step.getNonEmptyString("type")).equals(Key.ce("zip"))) {
                    return instance.plugin.dataFolderPath().resolve(step.getNonEmptyString("path")).toAbsolutePath().normalize();
                }
            }
        }
        throw new IllegalStateException("No resource pack workflow contains a ZIP output step");
    }

    public void setObf(boolean enable) {
        this.resource_pack$protection$obfuscation$enable = enable;
    }

    public static boolean optimizeTexture() {
        return instance.resource_pack$optimization$texture$enable;
    }

    public static long optimizationCacheSize() {
        return instance.resource_pack$optimization$cache_size * 1024L * 1024L;
    }

    public static Set<String> optimizeTextureExclude() {
        return instance.resource_pack$optimization$texture$exlude;
    }

    public static boolean optimizeJson() {
        return instance.resource_pack$optimization$json$enable;
    }

    public static Set<String> optimizeJsonExclude() {
        return instance.resource_pack$optimization$json$exclude;
    }

    public static int zopfliIterations() {
        return instance.resource_pack$optimization$texture$zopfli_iterations;
    }

    public static boolean enableDefaultDropDisplay() {
        return instance.item$default_drop_display$enable;
    }

    public static String defaultDropDisplayFormat() {
        return instance.item$default_drop_display$format;
    }

    public static boolean enableItemDataFixerUpper() {
        return instance.item$data_fixer_upper$enable;
    }

    public static int itemDataFixerUpperFallbackVersion() {
        return instance.item$data_fixer_upper$fallback_version;
    }

    public static Equipment3DOptions equipment3DOptions() {
        return instance.equipment$3d;
    }

    public static boolean enableEquipmentLod() {
        return instance.equipment$3d$lod$enable;
    }

    public static double equipmentLodDistance() {
        return instance.equipment$3d$lod$distance;
    }

    public static boolean enableEntityCulling() {
        return instance.client_optimization$entity_culling$enable;
    }

    public static boolean entityCullingKeepInvisibleHitboxes() {
        return instance.client_optimization$entity_culling$keep_invisible_hitboxes;
    }

    public static boolean entityCullingUpdateDisplayViewRange() {
        return instance.client_optimization$entity_culling$update_display_view_range;
    }

    public static int entityCullingViewDistance() {
        return instance.client_optimization$entity_culling$view_distance;
    }

    public static int entityCullingThreads() {
        return instance.client_optimization$entity_culling$threads;
    }

    public static int entityCullingCheckInterval() {
        return instance.client_optimization$entity_culling$check_interval;
    }

    public static boolean enableEntityCullingRateLimiting() {
        return instance.client_optimization$entity_culling$rate_limiting$enable;
    }

    public static int entityCullingRateLimitingBucketSize() {
        return instance.client_optimization$entity_culling$rate_limiting$bucket_size;
    }

    public static int entityCullingRateLimitingRestorePerTick() {
        return instance.client_optimization$entity_culling$rate_limiting$restore_per_tick;
    }

    public static boolean entityCullingRayTracing() {
        return instance.client_optimization$entity_culling$ray_tracing;
    }

    public static boolean isPacketIgnored(Class<?> clazz) {
        return instance.debug$ignored_packets.contains(clazz.toString());
    }

    public static boolean multiThreadedConfigLoad() {
        return instance.misc$multi_threaded_configuration_load;
    }

    public static Set<Key> bedrockVanillaDisplayItems() {
        return instance.bedrock$display_entity$vanilla_items;
    }

    public static List<ExternalItemModel> bedrockExternalItemModels() {
        return instance.bedrock$item$external;
    }

    public static BedrockEntitySettings bedrockEntities() {
        return instance.bedrockEntities;
    }

    public static List<String> bedrockVanillaDisplayBlocks() {
        return instance.bedrock$display_entity$vanilla_blocks;
    }

    public static boolean bedrockEnabled() {
        return instance.bedrock$enable;
    }

    public static String bedrockIdentificationNamePrefix() {
        return instance.bedrock$additional_identification$name_prefix;
    }

    public static boolean identifyBedrockByFloodgateUuid() {
        return instance.bedrock$additional_identification$floodgate_uuid;
    }

    public static boolean identifyBedrockByGeyserBrand() {
        return instance.bedrock$additional_identification$geyser_brand;
    }

    public static boolean enableProxy() {
        return instance.resource_pack$delivery$proxy$enable;
    }

    public static int proxyPort() {
        return instance.resource_pack$delivery$proxy$port;
    }

    public static String proxyHost() {
        return instance.resource_pack$delivery$proxy$host;
    }

    public static String proxyUsername() {
        return instance.resource_pack$delivery$proxy$username;
    }

    public static String proxyPassword() {
        return instance.resource_pack$delivery$proxy$password;
    }

    public static String proxyScheme() {
        return instance.resource_pack$delivery$proxy$scheme;
    }

    public static boolean generationNoise() {
        return instance.chunk_system$generation$noise;
    }

    public static boolean generationStructure() {
        return instance.chunk_system$generation$structure;
    }

    public static boolean generationCarver() {
        return instance.chunk_system$generation$carver;
    }

    public static boolean generationFeature() {
        return instance.chunk_system$generation$feature;
    }

    public static boolean generationSurface() {
        return instance.chunk_system$generation$surface;
    }

    public static boolean enableAttributeSystem() {
        return instance.attribute$enable;
    }

    public static boolean enableDamageIndicator() {
        return instance.damage_indicator$enable;
    }

    public static boolean delayDamageIndicatorOneTick() {
        return instance.damage_indicator$delay_one_tick;
    }

    public static DamageVisibility damageIndicatorDefaultVisibility() {
        return instance.damage_indicator$default_visibility;
    }

    public static List<DamageIndicator> damageIndicatorSchemes() {
        return instance.damage_indicator$schemes.get();
    }

    public static boolean enableHealthScaling() {
        return instance.attribute$health_scaling$enable;
    }

    public static double healthScalingThreshold() {
        return instance.attribute$health_scaling$threshold;
    }

    public static double healthScalingVisualMaxHealth() {
        return instance.attribute$health_scaling$visual_max_health;
    }

    public static boolean disableVanillaDamageParticles() {
        return instance.damage_indicator$disable_vanilla_particles;
    }

    private List<DamageIndicator> parseDamageIndicatorSchemes(YamlDocument config) {
        List<ResourceException> errors = new ArrayList<>();
        CollectingConfigReader reader = new CollectingConfigReader(config, this.configFilePath, errors);
        List<DamageIndicator> schemes = reader.getList("damage-indicator.schemes", value -> DamageIndicators.fromConfig(value.getAsSection()));
        this.reportErrors(errors);
        return schemes;
    }

    public YamlDocument loadYamlConfig(String filePath, YamlUpgradePipeline pipeline) {
        try (InputStream inputStream = new FileInputStream(resolveConfig(filePath).toFile());
             InputStream defaultInputStream = this.plugin.resourceStream(filePath)) {
            YamlDocument document = this.yaml.load(inputStream);
            if (defaultInputStream == null) {
                return document;
            }
            return pipeline.upgrade(document, this.yaml.load(defaultInputStream));
        } catch (IOException e) {
            this.plugin.logger().error("Failed to load config " + filePath, e);
            return null;
        }
    }

    public YamlDocument loadYamlData(Path file) {
        try (InputStream inputStream = Files.newInputStream(file)) {
            return this.yaml.load(inputStream);
        } catch (IOException e) {
            this.plugin.logger().error("Failed to load config " + file, e);
            return null;
        }
    }

    public Path resolveConfig(String filePath) {
        if (filePath == null || filePath.isEmpty()) {
            throw new IllegalArgumentException("ResourcePath cannot be null or empty");
        }
        filePath = filePath.replace('\\', '/');
        Path configFile = this.plugin.dataFolderPath().resolve(filePath);
        // if the config doesn't exist, create it based on the template in the resources dir
        if (!Files.exists(configFile)) {
            try {
                Files.createDirectories(configFile.getParent());
            } catch (IOException ignored) {
            }
            try (InputStream is = this.plugin.resourceStream(filePath)) {
                if (is == null) {
                    throw new IllegalArgumentException("The embedded resource '" + filePath + "' cannot be found");
                }
                Files.copy(is, configFile);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return configFile;
    }

    private Path resolvePath(String path) {
        return FileUtils.isAbsolute(path) ? Path.of(path) : this.plugin.dataFolderPath().resolve(path);
    }

    public YamlDocument settings() {
        if (this.config == null) {
            throw new IllegalStateException("Main config not loaded");
        }
        return this.config;
    }

    public static Config instance() {
        return instance;
    }
}
