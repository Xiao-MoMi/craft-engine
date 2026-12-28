package net.momirealms.craftengine.core.pack.bedrock.model;

import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.equipment.Equipment;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.item.network.ItemModelMappings;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.bedrock.block.JavaBlockModelResolver;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public final class JavaModelResources {
    private final JavaResourcePack pack;
    private final JavaModelResolver models;
    private final JavaPackTextureSource textures;
    private final JavaBlockModelResolver blockModels;
    private final Map<Key, ModelBasedEquipment> armor = new HashMap<>();
    private final Map<Key, Key> helmetModels = new HashMap<>();

    public JavaModelResources(JavaResourcePack pack, BedrockTextureRescaleSettings rescale) {
        this.pack = pack;
        this.models = new JavaModelResolver(pack);
        this.textures = new JavaPackTextureSource(pack, rescale);
        this.blockModels = new JavaBlockModelResolver(this);
    }

    public JavaResourcePack pack() {
        return this.pack;
    }

    public JavaModelResolver models() {
        return this.models;
    }

    public JavaPackTextureSource textures() {
        return this.textures;
    }

    public JavaBlockModelResolver blockModels() {
        return this.blockModels;
    }

    public void indexArmor(Collection<Equipment> equipments) {
        Map<Key, Key> mappings = ItemModelMappings.activeMappings();
        for (Equipment equipment : equipments) {
            if (equipment instanceof ModelBasedEquipment model) {
                Key head = model.assetForSlot(EquipmentSlot.HEAD);
                this.helmetModels.put(mappings.getOrDefault(head, head), head);
                this.armor.put(head, model);
                this.armor.put(model.assetForSlot(EquipmentSlot.CHEST), model);
                this.armor.put(model.assetForSlot(EquipmentSlot.LEGS), model);
                this.armor.put(model.assetForSlot(EquipmentSlot.FEET), model);
            }
        }
    }

    @Nullable
    public Key helmetAsset(Key itemModel) {
        return this.helmetModels.get(itemModel);
    }

    @Nullable
    public ModelBasedEquipment armor(Key asset, EquipmentSlot slot) {
        ModelBasedEquipment model = this.armor.get(asset);
        return model != null && asset.equals(model.assetForSlot(slot)) ? model : null;
    }
}
