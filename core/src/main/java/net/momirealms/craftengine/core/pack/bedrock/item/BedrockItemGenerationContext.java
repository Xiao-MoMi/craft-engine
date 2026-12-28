package net.momirealms.craftengine.core.pack.bedrock.item;

import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceIds;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockBlockDefinitions;
import net.momirealms.craftengine.core.pack.bedrock.equipment.BedrockEquipmentResources;
import net.momirealms.craftengine.core.pack.bedrock.item.animation.BedrockPlayerAnimations;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks;
import net.momirealms.craftengine.core.pack.bedrock.model.JavaModelResources;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTerrainAtlas;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.nio.file.Path;

public final class BedrockItemGenerationContext {
    private final BedrockItemAssets assets;
    private final BedrockEquipmentResources equipment;
    private final BedrockItemDisplayBlocks itemDisplayBlocks;
    private final BedrockPlayerAnimations playerAnimations = new BedrockPlayerAnimations();

    public BedrockItemGenerationContext(JavaModelResources resources, BedrockItemAssets assets, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) {
        this.assets = assets;
        this.equipment = new BedrockEquipmentResources(resources, assets);
        this.itemDisplayBlocks = new BedrockItemDisplayBlocks(atlas, blockDefinitions, assets);
    }

    public BedrockEquipmentResources equipment() {
        return this.equipment;
    }

    public static Key headId(Key id) {
        return id.withSameNamespace(id.value() + "_view_head");
    }

    public void commitItem(Key base, Key source) throws IOException {
        BedrockResourceIds identifiers = this.assets.identifiers();
        if (!identifiers.belongsTo(base, source)) {
            identifiers.claimItem(base, source);
        }
        this.itemDisplayBlocks.commitItem();
        this.assets.commitItem();
    }

    public void discardItem(Key source) {
        this.assets.discardItem();
        this.itemDisplayBlocks.discardItem();
        this.assets.identifiers().discardItem(source, this::discardVariant);
    }

    private void discardVariant(Key id) {
        this.playerAnimations.discard(id);
        this.equipment.discard(id);
    }

    public Path root() {
        return this.assets.root();
    }

    public BedrockItemAssets assets() {
        return this.assets;
    }

    public BedrockItemDisplayBlocks itemDisplayBlocks() {
        return this.itemDisplayBlocks;
    }

    public BedrockPlayerAnimations playerAnimations() {
        return this.playerAnimations;
    }
}
