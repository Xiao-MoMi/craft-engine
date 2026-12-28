package net.momirealms.craftengine.core.item.equipment;

import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.processor.NetworkItemProcessor;
import net.momirealms.craftengine.core.item.processor.OverwritableEquippableAssetIdProcessor;
import net.momirealms.craftengine.core.item.setting.value.EquipmentFallback;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DPackGenerator;
import net.momirealms.craftengine.core.pack.model.bbmodel.BBModelConverter;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class ModelBasedEquipment extends AbstractEquipment {
    private static final String[] EXPORT_HELMET_AS_ARMOR = ConfigKeys.of("export_helmet_as_armor");
    public static final EquipmentFactory<ModelBasedEquipment> FACTORY = (pack, path, id, section) -> {
        if (!VersionHelper.isOrAbove1_21_6) {
            throw new KnownResourceException("resource.equipment.3d_version", section.assemblePath("type"));
        }
        Path blueprint = BBModelConverter.resolveBlueprint(pack, path, section.getNonEmptyString("blueprint")).file();
        if (!Files.isRegularFile(blueprint)) {
            throw new KnownResourceException("resource.model.bbmodel.invalid_file", section.assemblePath("blueprint"), blueprint.toAbsolutePath().toString());
        }
        return new ModelBasedEquipment(id, blueprint, section);
    };
    private final EnumMap<EquipmentSlot, Key> assets = new EnumMap<>(EquipmentSlot.class);
    private final Map<EquipmentSlot, EquipmentFallback> fallbacks;
    private final double defaultDistance;
    private final List<NetworkItemProcessor> modifiers;
    private final Path blueprint;
    private final boolean exportHelmetAsArmor;

    ModelBasedEquipment(Key assetId, Path blueprint, ConfigSection section) {
        super(assetId);
        this.blueprint = blueprint;
        this.exportHelmetAsArmor = section.getBoolean(EXPORT_HELMET_AS_ARMOR, Config.equipment3DOptions().exportHelmetAsArmor());
        this.assets.put(EquipmentSlot.HEAD, assetId.withSameNamespace(assetId.value() + "_head_piece"));
        this.assets.put(EquipmentSlot.CHEST, assetId.withSameNamespace(assetId.value() + "_chest_piece"));
        this.assets.put(EquipmentSlot.LEGS, assetId.withSameNamespace(assetId.value() + "_legs_piece"));
        this.assets.put(EquipmentSlot.FEET, assetId.withSameNamespace(assetId.value() + "_feet_piece"));
        this.assets.put(EquipmentSlot.BODY, assetId.withSameNamespace(assetId.value() + "_body"));
        this.assets.put(EquipmentSlot.SADDLE, assetId.withSameNamespace(assetId.value() + "_saddle"));

        // 全局距离为 0 时，单个物品仍可指定正数距离，因此这里仅检查 LOD 总开关
        this.defaultDistance = Config.equipmentLodDistance();
        if (Config.enableEquipmentLod()) {
            EnumMap<EquipmentSlot, EquipmentFallback> fallbacks = new EnumMap<>(EquipmentSlot.class);
            for (EquipmentSlot slot : Equipment3DPackGenerator.fallbackSlots(blueprint, Config.packMaxVersion(), this.exportHelmetAsArmor)) {
                fallbacks.put(slot, new EquipmentFallback(flatAsset(this.assets.get(slot)), this.defaultDistance));
            }
            this.fallbacks = Map.copyOf(fallbacks);
        } else {
            this.fallbacks = Map.of();
        }
        this.modifiers = List.of(new OverwritableEquippableAssetIdProcessor(assetId, this::assetForSlot));
    }

    public static Key flatAsset(Key asset) {
        return asset.withSameNamespace(asset.value() + "_2d");
    }

    public Map<EquipmentSlot, EquipmentFallback> fallbacks(@Nullable Double distanceOverride) {
        double distance = distanceOverride == null ? this.defaultDistance : distanceOverride;
        if (distance <= 0 || this.fallbacks.isEmpty()) {
            return Map.of();
        }
        if (distance == this.defaultDistance) {
            return this.fallbacks;
        }
        EnumMap<EquipmentSlot, EquipmentFallback> overrides = new EnumMap<>(EquipmentSlot.class);
        this.fallbacks.forEach((slot, fallback) -> overrides.put(slot, new EquipmentFallback(fallback.assetId(), distance)));
        return Map.copyOf(overrides);
    }

    public Path blueprint() {
        return this.blueprint;
    }

    public boolean exportHelmetAsArmor() {
        return this.exportHelmetAsArmor;
    }

    @Nullable
    public Key assetForSlot(EquipmentSlot slot) {
        return this.assets.get(slot);
    }

    @Override
    public List<NetworkItemProcessor> modifiers() {
        return this.modifiers;
    }
}
