package net.momirealms.craftengine.bedrock.geyser.entity.display;

import org.geysermc.geyser.entity.BedrockEntityDefinition;
import org.geysermc.geyser.entity.EntityTypeBase;
import org.geysermc.geyser.entity.GeyserEntityType;
import org.geysermc.geyser.entity.VanillaEntityType;
import org.geysermc.geyser.entity.factory.EntityFactory;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;

final class DisplayEntityDefinitions {

    private DisplayEntityDefinitions() {
    }

    static <T extends Entity> VanillaEntityType<T> create(EntityFactory<T> factory,
                                                          EntityType type,
                                                          BedrockEntityDefinition bedrock,
                                                          EntityTypeBase<T> base) {
        return new VanillaEntityType<>(factory, GeyserEntityType.ofVanilla(type), base.width(), base.height(), base.offset(), bedrock, base.translators());
    }
}
