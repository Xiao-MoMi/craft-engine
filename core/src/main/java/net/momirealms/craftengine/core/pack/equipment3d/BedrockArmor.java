package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.item.equipment.ModelBasedEquipment;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BedrockArmor {
    private final String texture;
    private final Map<EquipmentSlot, JsonObject> pieces = new EnumMap<>(EquipmentSlot.class);
    private final Map<String, Equipment3DModel.Texture> fallbacks = new HashMap<>();
    private boolean wings;
    private boolean failed;

    private BedrockArmor(Key id) {
        this.texture = "textures/ce/equipment3d/" + id.namespace() + "/" + id.value();
    }

    public static BedrockArmor write(ModelBasedEquipment equipment, Path root, BedrockTextureRescaleSettings rescale) {
        BedrockArmor armor = new BedrockArmor(equipment.assetId());
        try {
            JsonObject source = GsonHelper.readJsonObjectFromFile(equipment.blueprint());
            if (source == null) {
                throw new IOException(TranslationManager.message("resource_pack.equipment3d.invalid_project"));
            }
            List<Equipment3DModel> models = Equipment3DModel.parse(source);
            armor.wings = models.stream().anyMatch(model -> model.type().equals("wings"));
            for (Equipment3DModel model : models) {
                if (model.type().equals("humanoid")) {
                    armor.convert(model, equipment, root, rescale);
                    break;
                }
            }
        } catch (IOException | RuntimeException exception) {
            armor.failed = true;
            armor.pieces.clear();
            String reason = exception.getLocalizedMessage();
            TranslationManager.warn("resource_pack.equipment3d.failed", equipment.assetId().asString(), equipment.blueprint().toString(), reason == null ? exception.getClass().getSimpleName() : reason);
        }
        return armor;
    }

    private void convert(Equipment3DModel model, ModelBasedEquipment equipment, Path root, BedrockTextureRescaleSettings rescale) throws IOException {
        // Keep the embedded flat layers available even if the 3D atlas cannot be decoded.
        Map<String, Integer> indices = Equipment3DTextures.indexTextures(model.textures());
        for (String layer : List.of("humanoid", "humanoid_leggings")) {
            int index = Equipment3DTextures.fallbackIndex(indices, layer);
            if (index >= 0) {
                this.fallbacks.put(layer, model.textures().get(index));
            }
        }
        BedrockArmorAtlas atlas = BedrockArmorAtlas.create(model);
        if (atlas == null) {
            throw new IOException(TranslationManager.message("resource_pack.equipment3d.texture.no_base"));
        }
        for (Equipment3DProfile.Piece piece : model.profile().pieces()) {
            EquipmentSlot slot = Equipment3DPackGenerator.slot(piece.pieceKey());
            String identifier = "geometry.ce.equipment3d." + ResourcePackUtils.bedrockResourceIdentifier(equipment.assetForSlot(slot));
            JsonObject geometry = BedrockArmorGeometry.create(model, slot, atlas, identifier);
            if (geometry != null) {
                this.pieces.put(slot, geometry);
            }
        }
        if (!this.pieces.isEmpty()) {
            ImageUtils.writePng(rescale.resize(atlas.image()), root.resolve(this.texture + ".png"));
        }
    }

    public String texture() {
        return this.texture;
    }

    @Nullable
    public JsonObject piece(EquipmentSlot slot) {
        return this.pieces.get(slot);
    }

    public boolean hasWings() {
        return this.wings;
    }

    public boolean failed() {
        return this.failed;
    }

    public static boolean isPacked(BufferedImage image) {
        return image.getRGB(0, 0) == Equipment3DLayer.MARKER;
    }

    @Nullable
    public BufferedImage fallback(String layer) throws IOException {
        Equipment3DModel.Texture texture = this.fallbacks.get(layer);
        if (texture == null) {
            return null;
        }
        Equipment3DTextures.Frame frame = BedrockArmorAtlas.firstFrame(Equipment3DImage.decode(texture.source()), texture);
        if (frame.width() != 2 * frame.height()) {
            throw new IOException("Invalid flat armor texture dimensions for " + texture.name());
        }
        BufferedImage image = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_ARGB);
        frame.copyTo(((DataBufferInt) image.getRaster().getDataBuffer()).getData(), 0);
        return image;
    }
}
