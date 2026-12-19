package net.momirealms.craftengine.core.pack.bedrock.item;

import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceIds;
import net.momirealms.craftengine.core.pack.bedrock.block.BedrockBlockDefinitions;
import net.momirealms.craftengine.core.pack.bedrock.item.animation.BedrockPlayerAnimations;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockAnimalEquipment;
import net.momirealms.craftengine.core.pack.bedrock.item.render.BedrockElytraEquipment;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockItemAssets;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTerrainAtlas;
import net.momirealms.craftengine.core.util.Key;

import java.io.IOException;
import java.nio.file.Path;

public final class BedrockItemGenerationContext {
    private final BedrockItemAssets assets;
    private final BedrockAnimalEquipment animalEquipment = new BedrockAnimalEquipment();
    private final BedrockElytraEquipment elytraEquipment = new BedrockElytraEquipment();
    private final BedrockItemDisplayBlocks itemDisplayBlocks;
    private final BedrockPlayerAnimations playerAnimations = new BedrockPlayerAnimations();

    public BedrockItemGenerationContext(Path root, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) {
        this.assets = new BedrockItemAssets(root, blockDefinitions.identifiers());
        this.itemDisplayBlocks = new BedrockItemDisplayBlocks(atlas, blockDefinitions);
    }

    public BedrockItemGenerationContext(BedrockItemAssets assets, BedrockTerrainAtlas atlas, BedrockBlockDefinitions blockDefinitions) {
        this.assets = assets;
        this.itemDisplayBlocks = new BedrockItemDisplayBlocks(atlas, blockDefinitions, assets);
    }

    public BedrockAnimalEquipment animalEquipment() {
        return this.animalEquipment;
    }

    public static Key headId(Key id) {
        return id.withSameNamespace(id.value() + "_view_head");
    }

    public void commitItem(Key base, Key source) throws IOException {
        BedrockResourceIds identifiers = this.assets.identifiers();
        if (!identifiers.belongsTo(base, source)) {
            identifiers.claimItem(base, source);
        }
        this.itemDisplayBlocks.commitItem(this.root());
        this.assets.commitItem();
    }

    public void discardItem(Key source) {
        this.assets.discardItem();
        this.itemDisplayBlocks.discardItem();
        this.assets.identifiers().discardItem(source, this::discardVariant);
    }

    private void discardVariant(Key id) {
        this.playerAnimations.discard(id);
        this.animalEquipment.discard(id);
        this.elytraEquipment.discard(id);
    }

    public BedrockElytraEquipment elytraEquipment() {
        return this.elytraEquipment;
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
