package net.momirealms.craftengine.core.item.equipment;

import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.processor.NetworkItemProcessor;
import net.momirealms.craftengine.core.item.processor.OverwritableEquippableAssetIdProcessor;
import net.momirealms.craftengine.core.pack.model.bbmodel.BBModelConverter;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;

public final class ModelBasedEquipment extends AbstractEquipment {
    public static final EquipmentFactory<ModelBasedEquipment> FACTORY = (pack, path, id, section) -> {
        if (!VersionHelper.isOrAbove1_21_6) {
            throw new KnownResourceException("resource.equipment.3d_version", section.assemblePath("type"));
        }
        Path blueprint = BBModelConverter.resolveBlueprint(pack, path, section.getNonEmptyString("blueprint")).file();
        if (!Files.isRegularFile(blueprint)) {
            throw new KnownResourceException("resource.model.bbmodel.invalid_file", section.assemblePath("blueprint"), blueprint.toAbsolutePath().toString());
        }
        return new ModelBasedEquipment(id, blueprint);
    };
    private final EnumMap<EquipmentSlot, Key> assets = new EnumMap<>(EquipmentSlot.class);
    private final List<NetworkItemProcessor> modifiers;
    private final Path blueprint;

    public ModelBasedEquipment(Key assetId, Path blueprint) {
        super(assetId);
        this.blueprint = blueprint;
        this.assets.put(EquipmentSlot.HEAD, assetId.withSameNamespace(assetId.value() + "_head_piece"));
        this.assets.put(EquipmentSlot.CHEST, assetId.withSameNamespace(assetId.value() + "_chest_piece"));
        this.assets.put(EquipmentSlot.LEGS, assetId.withSameNamespace(assetId.value() + "_legs_piece"));
        this.assets.put(EquipmentSlot.FEET, assetId.withSameNamespace(assetId.value() + "_feet_piece"));
        this.assets.put(EquipmentSlot.BODY, assetId.withSameNamespace(assetId.value() + "_body"));
        this.assets.put(EquipmentSlot.SADDLE, assetId.withSameNamespace(assetId.value() + "_saddle"));
        this.modifiers = List.of(new OverwritableEquippableAssetIdProcessor(assetId, this::assetForSlot));
    }

    public Path blueprint() {
        return this.blueprint;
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
