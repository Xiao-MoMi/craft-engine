package net.momirealms.craftengine.core.pack.bedrock.block;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.core.pack.bedrock.BedrockResourceIds;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VectorUtils;

import java.io.IOException;
import java.nio.file.Path;

public final class BedrockBlockDefinitions {
    private final JsonObject definitions = new JsonObject();
    private final BedrockResourceIds identifiers;

    public BedrockBlockDefinitions() {
        this(new BedrockResourceIds());
    }

    public BedrockBlockDefinitions(BedrockResourceIds identifiers) {
        this.identifiers = identifiers;
    }

    public BedrockResourceIds identifiers() {
        return this.identifiers;
    }

    public void register(String name, String sound, Key source) throws IOException {
        String id = BedrockPackLayout.GEYSER_CUSTOM_BLOCK_PREFIX + name;
        this.identifiers.claimDefinition(id, source);
        JsonObject block = new JsonObject();
        block.addProperty("sound", sound);
        this.definitions.add(id, block);
    }

    public void write(Path root) throws IOException {
        if (!this.definitions.isEmpty()) {
            this.definitions.add(BedrockPackLayout.FORMAT_VERSION, VectorUtils.toJson(1, 1, 0));
            GsonHelper.writeJsonFile(this.definitions, root.resolve("blocks.json"));
        }
    }
}
