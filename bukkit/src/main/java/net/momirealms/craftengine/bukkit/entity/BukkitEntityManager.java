package net.momirealms.craftengine.bukkit.entity;

import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.momirealms.craftengine.bukkit.entity.listener.*;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.injector.CustomMobGenerator;
import net.momirealms.craftengine.bukkit.plugin.listener.AbstractListener;
import net.momirealms.craftengine.bukkit.util.EquipmentSlotUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.attribute.equipment.EquipmentSetSlot;
import net.momirealms.craftengine.core.entity.AbstractEntityManager;
import net.momirealms.craftengine.core.entity.Entity;
import net.momirealms.craftengine.core.entity.EntityDefinition;
import net.momirealms.craftengine.core.entity.LivingEntityHolder;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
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
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.storage.ValueInputProxy;
import org.bukkit.*;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.incendo.cloud.suggestion.Suggestion;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BukkitEntityManager extends AbstractEntityManager {
    private static final NamespacedKey ENTITY_ID = KeyUtils.toNamespacedKey(Key.ce("entity_id"));
    private static final String SAVED_ID = ENTITY_ID.toString();
    private static BukkitEntityManager instance;
    private volatile Map<Key, EntityDefinition> publishedDefinitions = Map.of();
    private final BukkitCraftEngine plugin;
    private final EntityListener entityListener;
    private final BukkitEntityListener bukkitEntityListener;
    private final PaperEntityListener paperEntityListener;
    private final AbstractListener paperEquipmentListener;

    public BukkitEntityManager(BukkitCraftEngine plugin) {
        super(plugin);
        this.plugin = plugin;
        this.entityListener = new EntityListener(this);
        this.bukkitEntityListener = new BukkitEntityListener(this);
        this.paperEntityListener = VersionHelper.hasPaperPatch ? new PaperEntityListener(this) : null;
        this.paperEquipmentListener = VersionHelper.hasPaperPatch && VersionHelper.isOrAbove1_21_4 ? new PaperEquipmentListener(this) : null;
        instance = this;
    }

    public static BukkitEntityManager instance() {
        return instance;
    }

    @Override
    public void delayedInit() {
        this.entityListener.register();
    }

    public static Object selectCustomFactory(Object type, Object source) {
        CustomMobGenerator generator = CustomMobGenerator.byType(type);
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
    protected void validateEntityBase(Key id, Key base, ConfigSection section) {
        CustomMobGenerator generator = CustomMobGenerator.byBase(base);
        if (generator == null) {
            throw new KnownResourceException("resource.entity.unsupported_base", section.assemblePath("base"), base.asString());
        }
        if (RegistryProxy.INSTANCE.keySet(BuiltInRegistriesProxy.ENTITY_TYPE).contains(KeyUtils.toIdentifier(id))) {
            throw new KnownResourceException("resource.entity.vanilla_id", section.path(), id.asString());
        }
        generator.factory();
    }

    public List<Suggestion> spawnSuggestions() {
        Map<Key, EntityDefinition> definitions = this.publishedDefinitions;
        if (definitions == null) {
            return List.of();
        }
        return definitions.values()
                .stream()
                .filter(definition -> definition.base() != null)
                .map(definition -> Suggestion.suggestion(definition.id().asString()))
                .toList();
    }

    public void tickBehaviors(CustomMob mob) {
        if (EntityProxy.INSTANCE.isRemoved(mob)) {
            return;
        }
        MobDefinitionBinding binding = binding(mob);
        if (binding != null) {
            binding.tickBehaviors(mob);
        }
    }

    public boolean canTickMobGoals(Object entity) {
        if (!(entity instanceof CustomMob mob)) {
            return true;
        }
        MobDefinitionBinding binding = binding(mob);
        return binding != null && binding.canTickGoals(mob);
    }

    @Nullable
    public EntityDefinition getDefinitionOrNull(CustomMob mob) {
        MobDefinitionBinding binding = binding(mob);
        return binding == null ? null : binding.definition;
    }

    @Override
    @Nullable
    public EntityDefinition getDefinitionOrNull(Key id) {
        Map<Key, EntityDefinition> definitions = this.publishedDefinitions;
        return definitions == null ? null : definitions.get(id);
    }

    @Override
    @Nullable
    public EntityDefinition getDefinitionOrNull(Entity entity) {
        return entity.minecraftEntity() instanceof CustomMob mob ? getDefinitionOrNull(mob) : this.getDefinitionOrNull(entity.id());
    }

    public void publishDefinitions() {
        this.publishedDefinitions = Map.copyOf(super.entityDefinitions);
    }

    @Nullable
    private MobDefinitionBinding binding(CustomMob mob) {
        MobDefinitionBinding cached = mob.binding();
        if (cached != null) {
            return cached;
        }
        cached = mob.binding();
        if (cached != null) {
            return cached;
        }
        // Saved entities can arrive before the first complete configuration is available.
        Map<Key, EntityDefinition> definitions = this.publishedDefinitions;
        String id = getSavedCustomIdOrNull(mob);
        if (definitions == null || id == null || id.isEmpty()) {
            return null;
        }
        EntityDefinition definition = definitions.get(Key.ofCached(id));
        if (definition != null && !mob.baseType().equals(definition.base())) {
            definition = null;
        }
        cached = new MobDefinitionBinding(id, definition);
        mob.binding(cached);
        return cached;
    }

    @Nullable
    public String getCustomIdOrNull(Object entity) {
        if (entity instanceof CustomMob mob) {
            MobDefinitionBinding binding = mob.binding();
            if (binding != null) {
                return binding.id;
            }
        }
        return getSavedCustomIdOrNull(entity);
    }

    @Override
    public Key getEntityId(Entity entity) {
        if (entity.minecraftEntity() instanceof CustomMob mob) {
            String id = getCustomIdOrNull(mob);
            if (id != null && !id.isEmpty()) {
                return Key.ofCached(id);
            }
        }
        return super.getEntityId(entity);
    }

    public boolean spawn(EntityDefinition definition, Location location) {
        definition = this.getDefinitionOrNull(definition.id());
        if (definition == null || definition.base() == null) {
            return false;
        }
        CustomMobGenerator generator = CustomMobGenerator.byBase(definition.base());
        if (generator == null) {
            return false;
        }
        World world = location.getWorld();
        Object mob = generator.create(CraftWorldProxy.INSTANCE.getWorld(world));
        EntityProxy.INSTANCE.setPos(mob, location.getX(), location.getY(), location.getZ());
        EntityProxy.INSTANCE.setRot(mob, location.getYaw(), location.getPitch());
        org.bukkit.entity.Entity entity = EntityProxy.INSTANCE.getBukkitEntity(mob);
        entity.getPersistentDataContainer().set(ENTITY_ID, PersistentDataType.STRING, definition.id().asString());
        ((CustomMob) mob).binding(new MobDefinitionBinding(definition.id().asString(), definition));
        CraftRegionAccessorProxy.INSTANCE.addEntity(world, mob, CreatureSpawnEvent.SpawnReason.CUSTOM);
        boolean inWorld = VersionHelper.isOrAbove1_20_3 ? EntityProxy.INSTANCE.isInWorld(mob) : entity.isValid();
        return inWorld && !EntityProxy.INSTANCE.isRemoved(mob);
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
        if (this.paperEntityListener != null) {
            this.paperEntityListener.setActive(active);
        }
        if (this.paperEquipmentListener != null) {
            this.paperEquipmentListener.setActive(active);
        }
        this.publishDefinitions();
    }

    @Override
    public void disable() {
        this.entityListener.unregister();
        this.bukkitEntityListener.setActive(false);
        if (this.paperEntityListener != null) {
            this.paperEntityListener.setActive(false);
        }
        if (this.paperEquipmentListener != null) {
            this.paperEquipmentListener.setActive(false);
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
}
