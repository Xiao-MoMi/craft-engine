package net.momirealms.craftengine.bedrock.geyser.pack;

import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.BedrockPackMetadata;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

public record GeyserPackMetadata(BedrockPackMetadata metadata, byte @Nullable [] icon) {

    Map<String, byte[]> newFiles() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        if (this.icon != null) {
            files.put(BedrockPackLayout.PACK_ICON, this.icon);
        }
        return files;
    }
}
