package net.momirealms.craftengine.core.item.setting;

import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.entity.projectile.ProjectileMeta;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.item.processor.EquippableProcessor;
import net.momirealms.craftengine.core.item.processor.FoodProcessor;
import net.momirealms.craftengine.core.item.processor.ItemProcessor;
import net.momirealms.craftengine.core.item.processor.NetworkItemProcessor;
import net.momirealms.craftengine.core.item.recipe.remainder.CraftRemainder;
import net.momirealms.craftengine.core.item.setting.value.*;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.util.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class ItemSettings {
    private static final Object NULL_VALUE = new Object();
    private final Object[] customData;
    int fuelTime;
    int breakPower = -1;
    Set<Key> tags = Set.of();
    Repairable repairable = Repairable.UNDEFINED;
    List<AnvilRepairItem> anvilRepairItems = List.of();
    List<AnvilRepairItem> anvilRepairMaterials = List.of();
    List<DragRepairItem> dragRepairItems = List.of();
    List<DragRepairItem> dragRepairMaterials = List.of();
    boolean renameable = true;
    boolean preventBreak = false;
    boolean disableVanillaBehavior = true;
    ProjectileMeta projectileMeta;
    Tristate dyeable = Tristate.UNDEFINED;
    FoodData foodData = null;
    Key consumeReplacement = null;
    CraftRemainder craftRemainder = null;
    Key fuelRemainder = null;
    List<DamageSource> invulnerable = List.of();
    boolean canEnchant = true;
    float compostProbability = 0.5f;
    boolean respectRepairableComponent = false;
    List<Key> ingredientSubstitutes = List.of();
    ItemEquipment equipment;
    EquipmentFallback equipmentFallback;
    Double equipmentLodDistance;
    Map<EquipmentSlot, EquipmentFallback> automaticFallbacks;
    Color dyeColor;
    Color fireworkColor;
    float keepOnDeathChance = 0f;
    float destroyOnDeathChance = 0f;
    String dropDisplay = Config.defaultDropDisplayFormat();
    LegacyChatFormatter glowColor = null;
    boolean triggerAdvancement = false;
    Set<Key> allowedProjectiles = Set.of();
    EquipmentSetPart equipmentSetPart;
    AttributeModifiers attributeModifiers;
    EquipmentPotionEffects equipmentPotionEffects;
    SharedModelData sharedModelData;

    private ItemSettings() {
        this(CustomItemSettingType.newDataArray());
    }

    private ItemSettings(Object[] customData) {
        this.customData = customData;
    }

    @SuppressWarnings("unchecked")
    public List<ItemProcessor> processors() {
        ArrayList<ItemProcessor> processors = new ArrayList<>();
        if (this.equipment != null) {
            boolean clientBoundData = this.equipment.clientBoundModel().asBoolean(Config.globalClientboundModel());
            EquipmentData data = this.equipment.equipmentData();
            if (data != null) {
                data.setAssetId(null);
                processors.add(new EquippableProcessor(data));
            }
            if (!clientBoundData) {
                processors.addAll(this.equipment.equipment().modifiers());
            }
        }
        if (this.foodData != null && VersionHelper.isOrAbove1_20_5) {
            processors.add(new FoodProcessor(this.foodData.nutrition(), this.foodData.saturation(), false));
        }
        Consumer<ItemProcessor> consumer = processors::add;
        for (int id = 0; id < this.customData.length; id++) {
            Object value = this.customData[id];
            if (value == null) {
                continue;
            }
            CustomItemSettingType<Object> type = (CustomItemSettingType<Object>) CustomItemSettingType.byId(id);
            BiConsumer<Object, Consumer<ItemProcessor>> processor = type.dataProcessor();
            if (processor != null) {
                processor.accept(value == NULL_VALUE ? null : value, consumer);
            }
        }
        return processors;
    }

    @SuppressWarnings("unchecked")
    public List<NetworkItemProcessor> clientBoundProcessors() {
        ArrayList<NetworkItemProcessor> processors = new ArrayList<>();
        if (this.equipment != null) {
            if (this.equipment.clientBoundModel().asBoolean(Config.globalClientboundModel())) {
                processors.addAll(this.equipment.equipment().modifiers());
            }
        }
        Consumer<NetworkItemProcessor> consumer = processors::add;
        for (int id = 0; id < this.customData.length; id++) {
            Object value = this.customData[id];
            if (value == null) {
                continue;
            }
            CustomItemSettingType<Object> type = (CustomItemSettingType<Object>) CustomItemSettingType.byId(id);
            BiConsumer<Object, Consumer<NetworkItemProcessor>> processor = type.clientBoundDataProcessor();
            if (processor != null) {
                processor.accept(value == NULL_VALUE ? null : value, consumer);
            }
        }
        return processors;
    }

    public void lateInit() {
        if (VersionHelper.isOrAbove26_1 && this.dyeColor != null) {
            Key dyesTag = Key.of("minecraft:dyes");
            if (this.tags.isEmpty()) {
                this.tags = Set.of(dyesTag);
            } else {
                this.tags.add(dyesTag);
            }
        }
    }

    public static ItemSettings of() {
        return new ItemSettings();
    }

    public static ItemSettings forItem(boolean isVanillaItem) {
        return of()
                .disableVanillaBehavior(!isVanillaItem)
                .triggerAdvancement(isVanillaItem)
                .respectRepairableComponent(respectsRepairableComponentByDefault(isVanillaItem));
    }

    static boolean respectsRepairableComponentByDefault(boolean isVanillaItem) {
        return isVanillaItem;
    }

    public static ItemSettings fromConfig(@Nullable ConfigSection section) {
        ItemSettings itemSettings = ItemSettings.of();
        if (section == null) return itemSettings;
        applyModifiers(itemSettings, section);
        return itemSettings;
    }

    public static ItemSettings ofFullCopy(ItemSettings settings) {
        ItemSettings newSettings = new ItemSettings(settings.customData.clone());
        newSettings.sharedModelData = settings.sharedModelData;
        newSettings.fuelTime = settings.fuelTime;
        newSettings.breakPower = settings.breakPower;
        newSettings.tags = settings.tags;
        newSettings.equipment = settings.equipment;
        newSettings.equipmentFallback = settings.equipmentFallback;
        newSettings.equipmentLodDistance = settings.equipmentLodDistance;
        newSettings.automaticFallbacks = settings.automaticFallbacks;
        newSettings.repairable = settings.repairable;
        newSettings.anvilRepairItems = settings.anvilRepairItems;
        newSettings.anvilRepairMaterials = settings.anvilRepairMaterials;
        newSettings.dragRepairItems = settings.dragRepairItems;
        newSettings.dragRepairMaterials = settings.dragRepairMaterials;
        newSettings.renameable = settings.renameable;
        newSettings.preventBreak = settings.preventBreak;
        newSettings.disableVanillaBehavior = settings.disableVanillaBehavior;
        newSettings.projectileMeta = settings.projectileMeta;
        newSettings.dyeable = settings.dyeable;
        newSettings.foodData = settings.foodData;
        newSettings.consumeReplacement = settings.consumeReplacement;
        newSettings.craftRemainder = settings.craftRemainder;
        newSettings.fuelRemainder = settings.fuelRemainder;
        newSettings.invulnerable = settings.invulnerable;
        newSettings.canEnchant = settings.canEnchant;
        newSettings.compostProbability = settings.compostProbability;
        newSettings.respectRepairableComponent = settings.respectRepairableComponent;
        newSettings.dyeColor = settings.dyeColor;
        newSettings.fireworkColor = settings.fireworkColor;
        newSettings.ingredientSubstitutes = settings.ingredientSubstitutes;
        newSettings.keepOnDeathChance = settings.keepOnDeathChance;
        newSettings.destroyOnDeathChance = settings.destroyOnDeathChance;
        newSettings.glowColor = settings.glowColor;
        newSettings.dropDisplay = settings.dropDisplay;
        newSettings.triggerAdvancement = settings.triggerAdvancement;
        newSettings.equipmentSetPart = settings.equipmentSetPart;
        newSettings.attributeModifiers = settings.attributeModifiers;
        newSettings.equipmentPotionEffects = settings.equipmentPotionEffects;
        return newSettings;
    }

    public static void applyModifiers(ItemSettings settings, ConfigSection section) {
        ExceptionCollector<KnownResourceException> collector = new ExceptionCollector<>(KnownResourceException.class);
        if (section != null) {
            for (String type : section.keySet()) {
                ConfigValue value = section.getValue(type);
                String key = StringUtils.normalizeSettingsType(type);
                collector.runCatching(() -> {
                    Optional.ofNullable(BuiltInRegistries.ITEM_SETTINGS_TYPE.getValue(Key.ce(key)))
                            .ifPresent(modifierType ->
                                    modifierType.factory().create(value).apply(settings));
                });
            }
        }
        collector.throwIfPresent();
    }

    @SuppressWarnings("unchecked")
    public <T> T getCustomData(CustomItemSettingType<T> type) {
        Object value = this.customData[type.id()];
        return value == NULL_VALUE ? null : (T) value;
    }

    public void clearCustomData() {
        Arrays.fill(this.customData, null);
    }

    @Nullable
    @SuppressWarnings("unchecked")
    public <T> T removeCustomData(CustomItemSettingType<?> type) {
        int id = type.id();
        Object value = this.customData[id];
        this.customData[id] = null;
        return value == NULL_VALUE ? null : (T) value;
    }

    public <T> void addCustomData(CustomItemSettingType<T> key, T value) {
        this.customData[key.id()] = value == null ? NULL_VALUE : value;
    }

    public ProjectileMeta projectileMeta() {
        return this.projectileMeta;
    }

    public boolean disableVanillaBehavior() {
        return this.disableVanillaBehavior;
    }

    public Repairable repairable() {
        return this.repairable;
    }

    public int fuelTime() {
        return this.fuelTime;
    }

    public int breakPower() {
        return this.breakPower;
    }

    public boolean renameable() {
        return this.renameable;
    }

    public boolean preventBreak() {
        return this.preventBreak;
    }

    public Set<Key> tags() {
        return this.tags;
    }

    public Tristate dyeable() {
        return this.dyeable;
    }

    public boolean canEnchant() {
        return this.canEnchant;
    }

    public List<AnvilRepairItem> repairItems() {
        return this.anvilRepairItems;
    }

    public List<DragRepairItem> dragRepairItems() {
        return this.dragRepairItems;
    }

    public List<AnvilRepairItem> repairMaterials() {
        return this.anvilRepairMaterials;
    }

    public List<DragRepairItem> dragRepairMaterials() {
        return this.dragRepairMaterials;
    }

    public boolean respectRepairableComponent() {
        return this.respectRepairableComponent;
    }

    public List<Key> ingredientSubstitutes() {
        return this.ingredientSubstitutes;
    }

    @Nullable
    public FoodData foodData() {
        return this.foodData;
    }

    @Nullable
    public Key consumeReplacement() {
        return this.consumeReplacement;
    }

    @Nullable
    public CraftRemainder craftRemainder() {
        return this.craftRemainder;
    }

    @Nullable
    public ItemEquipment equipment() {
        return this.equipment;
    }

    @Nullable
    public EquipmentFallback equipmentFallback() {
        return this.equipmentFallback;
    }

    public ItemSettings equipmentFallback(EquipmentFallback fallback) {
        this.equipmentFallback = fallback;
        this.equipmentLodDistance = null;
        this.updateAutomaticFallbacks();
        return this;
    }

    public ItemSettings equipmentLod(boolean enabled) {
        return this.equipmentLodDistance(enabled ? null : 0d);
    }

    public ItemSettings equipmentLodDistance(@Nullable Double distance) {
        this.equipmentFallback = null;
        this.equipmentLodDistance = distance;
        this.updateAutomaticFallbacks();
        return this;
    }

    private void updateAutomaticFallbacks() {
        this.automaticFallbacks = this.equipmentFallback == null && this.equipment != null && this.equipment.equipment() instanceof ModelBasedEquipment model
                ? model.fallbacks(this.equipmentLodDistance) : null;
    }

    public boolean hasEquipmentLod() {
        return this.equipmentFallback != null || (this.automaticFallbacks != null && !this.automaticFallbacks.isEmpty());
    }

    @Nullable
    public EquipmentFallback resolveEquipmentFallback(EquipmentData data) {
        if (data.assetId() == null) {
            return null;
        }
        if (this.equipmentFallback != null) {
            return this.equipmentFallback;
        }
        if (this.automaticFallbacks != null && this.equipment.equipment() instanceof ModelBasedEquipment model && data.assetId().equals(model.assetForSlot(data.slot()))) {
            return this.automaticFallbacks.get(data.slot());
        }
        return null;
    }

    @Nullable
    public Color dyeColor() {
        return this.dyeColor;
    }

    @Nullable
    public Color fireworkColor() {
        return this.fireworkColor;
    }

    public List<DamageSource> invulnerable() {
        return this.invulnerable;
    }

    public boolean triggerAdvancement() {
        return triggerAdvancement;
    }

    public float compostProbability() {
        return this.compostProbability;
    }

    public float keepOnDeathChance() {
        return this.keepOnDeathChance;
    }

    public float destroyOnDeathChance() {
        return this.destroyOnDeathChance;
    }

    @Nullable
    public LegacyChatFormatter glowColor() {
        return this.glowColor;
    }

    @Nullable
    public String dropDisplay() {
        return this.dropDisplay;
    }

    @Nullable
    public Key fuelRemainder() {
        return this.fuelRemainder;
    }

    public Set<Key> allowedProjectiles() {
        return this.allowedProjectiles;
    }

    @Nullable
    public EquipmentSetPart equipmentSetPart() {
        return this.equipmentSetPart;
    }

    @Nullable
    public AttributeModifiers attributeModifiers() {
        return this.attributeModifiers;
    }

    @Nullable
    public EquipmentPotionEffects equipmentPotionEffects() {
        return this.equipmentPotionEffects;
    }

    @Nullable
    public SharedModelData sharedModelData() {
        return this.sharedModelData;
    }

    public void sharedModelData(SharedModelData sharedModelData) {
        this.sharedModelData = sharedModelData;
    }

    public ItemSettings fireworkColor(Color color) {
        this.fireworkColor = color;
        return this;
    }

    public ItemSettings ingredientSubstitutes(List<Key> substitutes) {
        this.ingredientSubstitutes = substitutes;
        return this;
    }

    public ItemSettings dyeColor(Color color) {
        this.dyeColor = color;
        return this;
    }

    public ItemSettings repairItems(List<AnvilRepairItem> items) {
        this.anvilRepairItems = items;
        return this;
    }

    public ItemSettings dragRepairItems(List<DragRepairItem> items) {
        this.dragRepairItems = items;
        return this;
    }

    public ItemSettings repairMaterials(List<AnvilRepairItem> materials) {
        this.anvilRepairMaterials = materials;
        return this;
    }

    public ItemSettings dragRepairMaterials(List<DragRepairItem> materials) {
        this.dragRepairMaterials = materials;
        return this;
    }

    public ItemSettings consumeReplacement(Key key) {
        this.consumeReplacement = key;
        return this;
    }

    public ItemSettings craftRemainder(CraftRemainder craftRemainder) {
        this.craftRemainder = craftRemainder;
        return this;
    }

    public ItemSettings compostProbability(float chance) {
        this.compostProbability = chance;
        return this;
    }

    public ItemSettings repairable(Repairable repairable) {
        this.repairable = repairable;
        return this;
    }

    public ItemSettings canEnchant(boolean canEnchant) {
        this.canEnchant = canEnchant;
        return this;
    }

    public ItemSettings renameable(boolean renameable) {
        this.renameable = renameable;
        return this;
    }

    public ItemSettings preventBreak(boolean preventBreak) {
        this.preventBreak = preventBreak;
        return this;
    }

    public ItemSettings dropDisplay(String showName) {
        this.dropDisplay = showName;
        return this;
    }

    public ItemSettings projectileMeta(ProjectileMeta projectileMeta) {
        this.projectileMeta = projectileMeta;
        return this;
    }

    public ItemSettings disableVanillaBehavior(boolean disableVanillaBehavior) {
        this.disableVanillaBehavior = disableVanillaBehavior;
        return this;
    }

    public ItemSettings fuelTime(int fuelTime) {
        this.fuelTime = fuelTime;
        return this;
    }

    public ItemSettings breakPower(int breakPower) {
        this.breakPower = breakPower;
        return this;
    }

    public ItemSettings tags(Set<Key> tags) {
        this.tags = tags;
        return this;
    }

    public ItemSettings foodData(FoodData foodData) {
        this.foodData = foodData;
        return this;
    }

    public ItemSettings equipment(ItemEquipment equipment) {
        this.equipment = equipment;
        this.updateAutomaticFallbacks();
        return this;
    }

    public ItemSettings dyeable(Tristate bool) {
        this.dyeable = bool;
        return this;
    }

    public ItemSettings respectRepairableComponent(boolean respectRepairableComponent) {
        this.respectRepairableComponent = respectRepairableComponent;
        return this;
    }

    public ItemSettings invulnerable(List<DamageSource> invulnerable) {
        this.invulnerable = invulnerable;
        return this;
    }

    public ItemSettings keepOnDeathChance(float keepChance) {
        this.keepOnDeathChance = keepChance;
        return this;
    }

    public ItemSettings destroyOnDeathChance(float destroyChance) {
        this.destroyOnDeathChance = destroyChance;
        return this;
    }

    public ItemSettings glowColor(LegacyChatFormatter chatFormatter) {
        this.glowColor = chatFormatter;
        return this;
    }

    public ItemSettings triggerAdvancement(boolean triggerAdvancement) {
        this.triggerAdvancement = triggerAdvancement;
        return this;
    }

    public ItemSettings fuelRemainder(Key fuelRemainder) {
        this.fuelRemainder = fuelRemainder;
        return this;
    }

    public ItemSettings allowedProjectiles(Set<Key> allowedProjectiles) {
        this.allowedProjectiles = allowedProjectiles;
        return this;
    }

    public ItemSettings equipmentSetPart(EquipmentSetPart equipmentSetPart) {
        this.equipmentSetPart = equipmentSetPart;
        return this;
    }

    public ItemSettings attributeModifiers(AttributeModifiers attributeModifiers) {
        this.attributeModifiers = attributeModifiers;
        return this;
    }

    public ItemSettings equipmentPotionEffects(EquipmentPotionEffects equipmentPotionEffects) {
        this.equipmentPotionEffects = equipmentPotionEffects;
        return this;
    }
}
