package net.momirealms.craftengine.bukkit.entity;

import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurnitureManager;
import net.momirealms.craftengine.bukkit.entity.listener.*;
import net.momirealms.craftengine.bukkit.entity.projectile.BukkitProjectileManager;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.agent.RuntimePatcher;
import net.momirealms.craftengine.bukkit.plugin.injector.CustomEntityGenerator;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.bukkit.util.EquipmentSlotUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.ServerUtils;
import net.momirealms.craftengine.core.attribute.equipment.EquipmentSetSlot;
import net.momirealms.craftengine.core.entity.*;
import net.momirealms.craftengine.core.entity.behavior.ConfiguredEntityBehavior;
import net.momirealms.craftengine.core.entity.behavior.EntityBehaviors;
import net.momirealms.craftengine.core.entity.behavior.EntityController;
import net.momirealms.craftengine.core.entity.goal.Goal;
import net.momirealms.craftengine.core.entity.goal.GoalSelectorConfig;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.setting.EntitySettings;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.plugin.config.ResourceException;
import net.momirealms.craftengine.core.plugin.scheduler.SchedulerTask;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftRegionAccessorProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.persistence.CraftPersistentDataContainerProxy;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import net.momirealms.craftengine.proxy.minecraft.nbt.StringTagProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.DisplayProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.MobProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.projectile.ProjectileProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.ValueInputProxy;
import org.bukkit.*;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.incendo.cloud.suggestion.Suggestion;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class BukkitEntityManager extends AbstractEntityManager {
    private static final NamespacedKey ENTITY_ID = KeyUtils.toNamespacedKey(Key.ce("entity_id"));
    private static final String SAVED_ID = ENTITY_ID.toString();
    private static BukkitEntityManager instance;
    private volatile PublishedDefinitions publishedDefinitions;
    private final Set<CustomMob> pendingGoalInstallations = Collections.newSetFromMap(new IdentityHashMap<>());
    private final BukkitCraftEngine plugin;
    private final EntityListener entityListener;
    private final PaperEntityAttackListener paperEntityAttackListener;
    private final LegacyMobInteractListener legacyMobInteractListener;
    private final BukkitEntityListener bukkitEntityListener;
    private volatile boolean trackLivingEntities;
    private final AbstractListener paperEquipmentListener;
    private AbstractListener worldTrackingFallback;

    public BukkitEntityManager(BukkitCraftEngine plugin) {
        super(plugin);
        this.plugin = plugin;
        this.entityListener = new EntityListener(this);
        this.paperEntityAttackListener = VersionHelper.hasPaperPatch ? new PaperEntityAttackListener(this) : null;
        this.legacyMobInteractListener = VersionHelper.isOrAbove1_21_11 ? null : new LegacyMobInteractListener(this);
        this.bukkitEntityListener = new BukkitEntityListener(this);
        this.paperEquipmentListener = VersionHelper.hasPaperPatch && VersionHelper.isOrAbove1_21_4 ? new PaperEquipmentListener(this) : null;
        instance = this;
    }

    public static BukkitEntityManager instance() {
        return instance;
    }

    @Override
    public void delayedInit() {
        if (VersionHelper.hasPaperPatch && !RuntimePatcher.isEntityWorldHookInstalled()) {
            this.worldTrackingFallback = new PaperEntityLifecycleListener(this);
            this.worldTrackingFallback.register();
        }
        if (Config.enableCustomEntities()) {
            this.entityListener.register();
            if (this.paperEntityAttackListener != null) {
                this.paperEntityAttackListener.register();
            }
            if (this.legacyMobInteractListener != null) {
                this.legacyMobInteractListener.register();
            }
        }
    }

    public static Object selectCustomFactory(Object type, Object source) {
        CustomEntityGenerator generator = CustomEntityGenerator.byType(type);
        return generator != null && hasSavedCustomId(source) ? generator.factory() : null;
    }

    public static boolean hasSavedCustomId(Object source) {
        Object id;
        if (EntityProxy.CLASS.isInstance(source)) {
            String saved = getSavedCustomIdOrNull(source);
            return saved != null && !saved.isEmpty();
        } else if (VersionHelper.isOrAbove1_21_6) {
            Object values = ValueInputProxy.INSTANCE.child(source, "BukkitValues").orElse(null);
            return values != null && !ValueInputProxy.INSTANCE.getStringOr(values, SAVED_ID, "").isEmpty();
        } else {
            Object values = CompoundTagProxy.INSTANCE.get(source, "BukkitValues");
            if (!CompoundTagProxy.CLASS.isInstance(values)) {
                return false;
            }
            id = CompoundTagProxy.INSTANCE.get(values, SAVED_ID);
        }
        return StringTagProxy.CLASS.isInstance(id) && !StringTagProxy.INSTANCE.getData(id).isEmpty();
    }

    public static String getSavedCustomIdOrNull(Object entity) {
        Object container = CraftEntityProxy.INSTANCE.getPersistentDataContainer(EntityProxy.INSTANCE.getBukkitEntity(entity));
        Object tag = CraftPersistentDataContainerProxy.INSTANCE.getRaw(container).get(SAVED_ID);
        return StringTagProxy.CLASS.isInstance(tag) ? StringTagProxy.INSTANCE.getData(tag) : null;
    }

    @Override
    protected BukkitEntityDefinition parseEntityDefinition(Key id, ConfigSection section, Path path, Consumer<ResourceException> errors) {
        Key base = section.getKey("base");
        CustomEntityGenerator generator = null;
        GoalSelectorConfig goals = GoalSelectorConfig.EMPTY;
        GoalSelectorConfig targets = GoalSelectorConfig.EMPTY;
        List<ConfiguredEntityBehavior<?>> behaviors = List.of();
        if (base != null) {
            generator = this.resolveGenerator(id, base, section);
            Class<? extends Entity> ownerType = MobProxy.CLASS.isAssignableFrom(generator.baseClass()) ? Mob.class : Entity.class;
            ConfigSection selectors = section.getSection("selector");
            if (selectors != null && !Mob.class.isAssignableFrom(ownerType)) {
                throw new KnownResourceException("resource.entity.selector.requires_mob", selectors.path(), base.asString());
            }
            goals = GoalSelectorConfig.parse(selectors, Goal.Selector.GOAL, base, path, errors);
            targets = GoalSelectorConfig.parse(selectors, Goal.Selector.TARGET, base, path, errors);
            behaviors = EntityBehaviors.parse(section, base, ownerType, path, errors);
        }
        EntitySettings settings = EntitySettings.fromConfig(section.getSection("settings"));
        return new BukkitEntityDefinition(id, base, settings, goals, targets, behaviors, generator);
    }

    private CustomEntityGenerator resolveGenerator(Key id, Key base, ConfigSection section) {
        CustomEntityGenerator generator = CustomEntityGenerator.byBase(base);
        if (generator == null) {
            throw new KnownResourceException("resource.entity.unsupported_base", section.assemblePath("base"), base.asString());
        }
        if (RegistryProxy.INSTANCE.keySet(BuiltInRegistriesProxy.ENTITY_TYPE).contains(KeyUtils.toIdentifier(id))) {
            throw new KnownResourceException("resource.entity.vanilla_id", section.path(), id.asString());
        }
        generator.factory();
        return generator;
    }

    public List<Suggestion> spawnSuggestions() {
        PublishedDefinitions published = this.publishedDefinitions;
        return published == null ? List.of() : published.spawnSuggestions();
    }

    public void handleEntityWorldChange(Object handle, boolean added) {
        if (handle instanceof CustomEntity custom) {
            if (added) {
                this.onEntityAdded(custom);
            } else {
                this.onEntityRemoved(custom);
            }
        }
        if (LivingEntityProxy.CLASS.isInstance(handle)) {
            if (this.trackLivingEntities) {
                this.handleLivingEntityWorldChange(handle, added);
            }
        } else if (ProjectileProxy.CLASS.isInstance(handle)) {
            BukkitProjectileManager manager = BukkitProjectileManager.instance();
            if (added) {
                manager.handleProjectileAdded(handle);
            } else {
                manager.handleProjectileUnload(EntityProxy.INSTANCE.getId(handle));
            }
        } else if (DisplayProxy.ItemDisplayProxy.CLASS.isInstance(handle)) {
            if (added) {
                this.plugin.furnitureManager().handleFurnitureEntityAdded(handle);
            } else if (VersionHelper.hasPaperPatch || EntityProxy.INSTANCE.isRemoved(handle)) {
                this.plugin.furnitureManager().unloadFurnitureFromEntity(EntityProxy.INSTANCE.getId(handle), false);
            }
        } else if (added && BukkitFurnitureManager.NMS_COLLISION_ENTITY_CLASS.isInstance(handle)) {
            this.plugin.furnitureManager().removeCopiedColliderEntity(handle);
        } else if (!added && handle instanceof CollisionEntity) {
            this.plugin.furnitureManager().unregisterColliderEntity(EntityProxy.INSTANCE.getId(handle));
        }
    }

    private void handleLivingEntityWorldChange(Object handle, boolean added) {
        if (PlayerProxy.CLASS.isInstance(handle)) {
            if (added && VersionHelper.hasFoliaPatch && Config.shouldTrackEntity(EntityTypeKeys.PLAYER)) {
                BukkitServerPlayer serverPlayer = this.plugin.networkManager().getOnlineUser(EntityProxy.INSTANCE.getUUID(handle));
                if (serverPlayer != null && serverPlayer.isAlive()) {
                    this.trackLivingEntity(serverPlayer);
                }
            }
        } else if (!added) {
            this.untrackLivingEntity(EntityProxy.INSTANCE.getUUID(handle), false);
        } else if (Config.shouldTrackEntity(EntityUtils.getEntityType(handle))) {
            this.trackLivingEntity((LivingEntity) EntityUtils.adaptNMS(handle));
        }
    }

    private void onEntityAdded(CustomEntity entity) {
        EntityDefinitionBinding binding = this.binding(entity);
        if (binding != null) {
            binding.addedToWorld(entity);
        }
    }

    private void onEntityRemoved(CustomEntity entity) {
        EntityDefinitionBinding binding = entity.binding();
        if (binding != null) {
            binding.removedFromWorld();
        }
    }

    public void tickBehaviors(CustomEntity custom) {
        if (EntityProxy.INSTANCE.isRemoved(custom)) {
            return;
        }
        EntityDefinitionBinding binding = binding(custom);
        if (binding != null) {
            binding.tickBehaviors(custom);
        }
    }

    public boolean handlePlayerAttack(CustomEntity custom, Player player) {
        EntityDefinitionBinding binding = this.binding(custom);
        BukkitServerPlayer actor = BukkitAdaptor.adapt(player);
        return binding != null && actor != null && binding.controller(custom).handlePlayerAttack(actor);
    }

    public boolean handlePlayerInteract(CustomEntity custom, Player player, InteractionHand hand) {
        EntityDefinitionBinding binding = this.binding(custom);
        BukkitServerPlayer actor = BukkitAdaptor.adapt(player);
        return binding != null && actor != null && binding.controller(custom).handlePlayerInteract(actor, hand);
    }

    public boolean handleTravel(CustomEntity custom) {
        EntityDefinitionBinding binding = binding(custom);
        return binding != null && binding.handleTravel(custom);
    }

    public void onEntityLoaded(CustomEntity entity) {
        if (!(entity instanceof CustomMob mob)) {
            this.binding(entity);
            return;
        }
        // A region can finish loading a mob while the first definitions are being published.
        if (this.publishedDefinitions == null) {
            synchronized (this.pendingGoalInstallations) {
                if (this.publishedDefinitions == null) {
                    this.pendingGoalInstallations.add(mob);
                    return;
                }
            }
        }
        this.initializeLoadedMob(mob);
    }

    private void initializeLoadedMob(CustomMob mob) {
        org.bukkit.entity.Entity entity = EntityProxy.INSTANCE.getBukkitEntity(mob);
        if (!Bukkit.isPrimaryThread() || (VersionHelper.hasFoliaPatch && !Bukkit.isOwnedByCurrentRegion(entity))) {
            this.plugin.scheduler().platform().runDelayed(() -> this.installLoadedGoals(mob, entity), null, entity);
            return;
        }
        this.installLoadedGoals(mob, entity);
    }

    private void installLoadedGoals(CustomMob mob, org.bukkit.entity.Entity entity) {
        // A dimension change can transfer the Bukkit wrapper to a new NMS instance.
        if (CraftEntityProxy.INSTANCE.getEntity(entity) != mob || EntityProxy.INSTANCE.isRemoved(mob)) {
            return;
        }
        if (this.binding(mob) instanceof MobDefinitionBinding binding) {
            binding.initializeGoals(mob);
        }
    }

    @Nullable
    public EntityDefinition getDefinitionOrNull(CustomEntity custom) {
        EntityDefinitionBinding binding = binding(custom);
        return binding == null ? null : binding.definition;
    }

    public Map<Key, EntityDefinition> loadedEntities() {
        PublishedDefinitions published = this.publishedDefinitions;
        return published == null ? Map.of() : published.byId();
    }

    @Override
    @Nullable
    public BukkitEntityDefinition getDefinitionOrNull(Key id) {
        return (BukkitEntityDefinition) this.loadedEntities().get(id);
    }

    @Override
    @Nullable
    public EntityDefinition getDefinitionOrNull(Entity entity) {
        return entity.minecraftEntity() instanceof CustomEntity custom ? getDefinitionOrNull(custom) : this.getDefinitionOrNull(entity.id());
    }

    public void publishDefinitions() {
        Map<Key, EntityDefinition> byId = Map.copyOf(super.entityDefinitions);
        List<Suggestion> suggestions = byId.values().stream()
                .filter(definition -> definition.base() != null)
                .map(definition -> Suggestion.suggestion(definition.id().asString()))
                .toList();
        CustomMob[] pending;
        synchronized (this.pendingGoalInstallations) {
            this.publishedDefinitions = new PublishedDefinitions(byId, suggestions);
            if (this.pendingGoalInstallations.isEmpty()) {
                return;
            }
            pending = this.pendingGoalInstallations.toArray(CustomMob[]::new);
            this.pendingGoalInstallations.clear();
        }
        for (CustomMob mob : pending) {
            this.initializeLoadedMob(mob);
        }
    }

    @Nullable
    private EntityDefinitionBinding binding(CustomEntity custom) {
        EntityDefinitionBinding cached = custom.binding();
        if (cached != null) {
            return cached;
        }
        // Saved entities can arrive before the first complete configuration is available.
        PublishedDefinitions published = this.publishedDefinitions;
        String id = getSavedCustomIdOrNull(custom);
        if (published == null || id == null || id.isEmpty()) {
            return null;
        }
        EntityDefinition definition = published.byId().get(Key.ofCached(id));
        if (definition != null && !custom.baseType().equals(definition.base())) {
            definition = null;
        }
        cached = createBinding(custom, id, definition);
        custom.binding(cached);
        return cached;
    }

    @Nullable
    public String getCustomIdOrNull(Object entity) {
        if (entity instanceof CustomEntity custom) {
            EntityDefinitionBinding binding = custom.binding();
            if (binding != null) {
                return binding.id;
            }
        }
        return getSavedCustomIdOrNull(entity);
    }

    @Override
    public Key getEntityId(Entity entity) {
        if (entity.minecraftEntity() instanceof CustomEntity custom) {
            String id = getCustomIdOrNull(custom);
            if (id != null && !id.isEmpty()) {
                return Key.ofCached(id);
            }
        }
        return super.getEntityId(entity);
    }

    public boolean spawn(EntityDefinition definition, Location location) {
        return this.spawn(location, definition.id(), null) != null;
    }

    @SuppressWarnings("removal")
    @Nullable
    public org.bukkit.entity.Entity spawn(Location location, Key id, @Nullable Consumer<? super org.bukkit.entity.Entity> initializer) {
        BukkitEntityDefinition definition = this.getDefinitionOrNull(id);
        if (definition == null || definition.generator() == null) {
            return null;
        }
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        CustomEntity custom = definition.generator().create(CraftWorldProxy.INSTANCE.getWorld(world));
        EntityProxy.INSTANCE.setPos(custom, location.getX(), location.getY(), location.getZ());
        EntityProxy.INSTANCE.setRot(custom, location.getYaw(), location.getPitch());
        org.bukkit.entity.Entity entity = EntityProxy.INSTANCE.getBukkitEntity(custom);
        entity.getPersistentDataContainer().set(ENTITY_ID, PersistentDataType.STRING, definition.id().asString());
        EntityDefinitionBinding binding = createBinding(custom, definition.id().asString(), definition);
        custom.binding(binding);
        if (initializer != null) {
            initializer.accept(entity);
        }
        binding.initializeBehaviors(custom);
        // CraftBukkit finalizes equipment before this callback and adds the entity to the world afterwards.
        if (VersionHelper.isOrAbove1_20_2) {
            CraftRegionAccessorProxy.INSTANCE.addEntity(world, custom, CreatureSpawnEvent.SpawnReason.CUSTOM, BukkitEntityManager::initializeSpawnedGoals, true);
        } else {
            CraftRegionAccessorProxy.INSTANCE.addEntityLegacy(world, custom, CreatureSpawnEvent.SpawnReason.CUSTOM, BukkitEntityManager::initializeSpawnedGoals, true);
        }
        boolean inWorld = VersionHelper.isOrAbove1_20_3 ? EntityProxy.INSTANCE.isInWorld(custom) : entity.isValid();
        return inWorld && !EntityProxy.INSTANCE.isRemoved(custom) ? entity : null;
    }

    private static void initializeSpawnedGoals(org.bukkit.entity.Entity entity) {
        if (CraftEntityProxy.INSTANCE.getEntity(entity) instanceof CustomMob mob && mob.binding() instanceof MobDefinitionBinding binding) {
            binding.initializeGoals(mob);
        }
    }

    private static EntityDefinitionBinding createBinding(CustomEntity entity, String id, @Nullable EntityDefinition definition) {
        return entity instanceof CustomMob ? new MobDefinitionBinding(id, definition) : new EntityDefinitionBinding(id, definition);
    }

    @Override
    @Nullable
    public <T extends EntityController> T getControllerOrNull(Entity entity, Class<T> type) {
        return this.findController(entity.minecraftEntity(), type);
    }

    @Nullable
    public <T extends EntityController> T getControllerOrNull(org.bukkit.entity.Entity entity, Class<T> type) {
        return this.findController(CraftEntityProxy.INSTANCE.getEntity(entity), type);
    }

    @Nullable
    private <T extends EntityController> T findController(Object handle, Class<T> type) {
        if (!(handle instanceof CustomEntity entity)) {
            return null;
        }
        EntityDefinitionBinding binding = entity.binding();
        if (binding != null && binding.definition != null && binding.controller() != null) {
            for (int index = 0; index < binding.definition.behaviors().size(); index++) {
                T controller = binding.controller().get(type, index);
                if (controller != null) {
                    return controller;
                }
            }
        }
        return null;
    }

    public void handleEquipmentChanges(Object minecraftEntity, Map<?, ?> changes) {
        LivingEntityHolder holder = getEntityHolder(EntityProxy.INSTANCE.getUUID(minecraftEntity));
        if (holder == null) return;
        Map<EquipmentSetSlot, BukkitItem> replacements = new Object2ObjectArrayMap<>();
        for (Map.Entry<?, ?> entry : changes.entrySet()) {
            replacements.put(
                    EquipmentSetSlot.fromEquipmentSlot(EquipmentSlotUtils.fromNMSEquipmentSlot(entry.getKey())),
                    ItemStackUtils.wrap(entry.getValue())
            );
        }
        boolean setPiecesChanged = holder.applyEquipmentChangesAndReportSetChange(replacements);
        if (setPiecesChanged && EntityProxy.INSTANCE.getBukkitEntity(minecraftEntity) instanceof Player player) {
            EquipmentSetClientSlotUpdater.updateAfterEquipmentChange(player);
        }
    }

    @Override
    protected void onLivingEntityTracked(LivingEntityHolder holder) {
        if (!VersionHelper.hasFoliaPatch) return;
        UUID uuid = holder.entity.uuid();
        SchedulerTask task = this.plugin.scheduler().platform().runRepeating(
                holder::tick$folia,
                () -> retireLivingEntity(uuid, holder),
                1,
                1,
                holder.entity
        );
        holder.attachFoliaEntityTickTask(task);
        if (task.cancelled()) {
            retireLivingEntity(uuid, holder);
        }
    }

    @Override
    public void runDelayedSyncTasks() {
        boolean active = Config.enableEntityTracking();
        this.bukkitEntityListener.setActive(active);
        this.trackLivingEntities = active;
        if (this.paperEquipmentListener != null) {
            this.paperEquipmentListener.setActive(active);
        }
        this.publishDefinitions();
    }

    @Override
    public void disable() {
        synchronized (this.pendingGoalInstallations) {
            this.pendingGoalInstallations.clear();
        }
        this.entityListener.unregister();
        if (this.paperEntityAttackListener != null) {
            this.paperEntityAttackListener.unregister();
        }
        if (this.legacyMobInteractListener != null) {
            this.legacyMobInteractListener.unregister();
        }
        this.bukkitEntityListener.setActive(false);
        if (this.worldTrackingFallback != null) {
            this.worldTrackingFallback.unregister();
        }
        this.trackLivingEntities = false;
        if (this.paperEquipmentListener != null) {
            this.paperEquipmentListener.setActive(false);
        }
        if (!ServerUtils.isRunning()) {
            super.saveOnlinePlayerHealth();
        }
        super.disable();
    }

    @Override
    public List<Key> vanillaEntityIdsByTag(Key tag) {
        Tag<EntityType> bukkitTag = Bukkit.getTag(Tag.REGISTRY_ENTITY_TYPES, KeyUtils.toNamespacedKey(tag), EntityType.class);
        if (bukkitTag == null) return List.of();
        List<Key> result = new ArrayList<>();
        for (EntityType type : bukkitTag.getValues()) {
            result.add(KeyUtils.namespacedKeyToKey(type.getKey()));
        }
        return result;
    }

    private record PublishedDefinitions(Map<Key, EntityDefinition> byId, List<Suggestion> spawnSuggestions) {
    }
}
