package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DImage;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BedrockArmor {
    private final Map<String, Map<EquipmentSlot, List<Layer>>> pieces = new HashMap<>();
    private final Map<String, Equipment3DModel.Texture> fallbacks;

    private BedrockArmor(Map<String, Equipment3DModel.Texture> fallbacks) {
        this.fallbacks = fallbacks;
    }

    static BedrockArmor write(ModelBasedEquipment equipment, Path root, BedrockTextureRescaleSettings rescale) {
        List<Equipment3DModel> models;
        try {
            models = Equipment3DModel.read(equipment.blueprint());
        } catch (IOException | RuntimeException exception) {
            warn(equipment, exception);
            return new BedrockArmor(Map.of());
        }
        BedrockArmor armor = new BedrockArmor(Equipment3DModel.fallbackTextures(models));
        for (Equipment3DModel model : models) {
            String folder = switch (model.type()) {
                case "humanoid" -> "equipment3d";
                case "humanoid_baby" -> "baby_equipment3d";
                case "wings" -> "elytra3d";
                default -> null;
            };
            if (folder == null) {
                continue;
            }
            try {
                armor.pieces.put(model.type(), convert(model, equipment, root, rescale, folder));
            } catch (IOException | RuntimeException exception) {
                armor.pieces.put(model.type(), Map.of());
                warn(equipment, exception);
            }
        }
        return armor;
    }

    private static void warn(ModelBasedEquipment equipment, Exception exception) {
        String reason = exception.getLocalizedMessage();
        TranslationManager.warn("resource_pack.equipment3d.failed", equipment.assetId().asString(), equipment.blueprint().toString(), reason == null ? exception.getClass().getSimpleName() : reason);
    }

    private static Map<EquipmentSlot, List<Layer>> convert(Equipment3DModel model, ModelBasedEquipment equipment, Path root, BedrockTextureRescaleSettings rescale, String folder) throws IOException {
        List<BedrockArmorAtlas> atlases = BedrockArmorAtlas.create(model);
        if (atlases.isEmpty()) {
            throw new IOException(TranslationManager.message("resource_pack.equipment3d.texture.no_base"));
        }
        BedrockArmorGeometry geometry = new BedrockArmorGeometry(model, atlases);
        Key id = equipment.assetId();
        String path = "textures/ce/" + folder + "/" + id.namespace() + "/" + id.value();
        BedrockEquipmentTexture[] textures = new BedrockEquipmentTexture[atlases.size()];
        Map<EquipmentSlot, List<Layer>> pieces = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : geometry.slots()) {
            String identifier = "geometry.ce." + folder + "." + ResourcePackUtils.bedrockResourceIdentifier(model.type().equals("wings") ? id : equipment.assetForSlot(slot));
            List<Layer> layers = new ArrayList<>();
            for (int i = 0; i < atlases.size(); i++) {
                String suffix = i == 0 ? "" : ".layer_" + i;
                JsonObject mesh = geometry.write(slot, i, identifier + suffix);
                if (mesh == null) {
                    continue;
                }
                if (textures[i] == null) {
                    textures[i] = atlases.get(i).write(root, path + suffix, rescale);
                }
                layers.add(new Layer(textures[i], mesh));
            }
            if (!layers.isEmpty()) {
                pieces.put(slot, List.copyOf(layers));
            }
        }
        if (pieces.isEmpty()) {
            throw new IOException(TranslationManager.message("resource_pack.equipment3d.no_bones"));
        }
        return pieces;
    }

    boolean needsProfile(String profile) {
        return this.pieces.isEmpty() || this.pieces.containsKey(profile);
    }

    List<Layer> layers(String profile, EquipmentSlot slot) {
        Map<EquipmentSlot, List<Layer>> slots = this.pieces.get(profile);
        return slots == null ? List.of() : slots.getOrDefault(slot, List.of());
    }

    record Layer(BedrockEquipmentTexture texture, @Nullable JsonObject geometry) {
    }

    @Nullable
    BufferedImage fallback(String layer) throws IOException {
        Equipment3DModel.Texture texture = this.fallbacks.get(layer);
        if (texture == null) {
            return null;
        }
        Equipment3DAnimation.Frame frame = BedrockArmorAtlas.firstFrame(Equipment3DImage.decode(texture.source()), texture);
        if (frame.width() != (layer.equals("humanoid_baby") ? 1 : 2) * frame.height()) {
            throw new IOException("Invalid flat armor texture dimensions for " + texture.name());
        }
        BufferedImage image = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_ARGB);
        frame.copyTo(((DataBufferInt) image.getRaster().getDataBuffer()).getData(), 0);
        return image;
    }
}
