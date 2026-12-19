package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class BedrockPackOutput {
    private static final String ICON = "pack_icon.png";
    private final Path pack;
    private final Path data;
    private final Path icon;
    private final boolean protection;
    private final BedrockDefinitionIndex definitions = new BedrockDefinitionIndex();
    private final BedrockRegistrationPlans plans = new BedrockRegistrationPlans();

    public BedrockPackOutput(FileSystem fileSystem, boolean protection) {
        this.pack = fileSystem.getPath("bedrock").toAbsolutePath();
        this.data = fileSystem.getPath("extension-data").toAbsolutePath();
        this.icon = this.pack.resolveSibling(ICON);
        this.protection = protection;
    }

    public Path pack() {
        return this.pack;
    }

    public Path data() {
        return this.data;
    }

    public boolean protection() {
        return this.protection;
    }

    public BedrockRegistrationPlans plans() {
        return this.plans;
    }

    public BedrockItemAssets createItemAssets() {
        return new BedrockItemAssets(this.pack, this.definitions);
    }

    public void copyIcon(JavaResourcePack resources) throws IOException {
        try (InputStream input = resources.openCustomResource("pack.png")) {
            if (input != null) {
                Files.copy(input, this.icon);
            }
        }
    }

    public void finish(Path destination, String name, String description) throws IOException {
        this.finishDefinitions();
        if (Files.exists(this.icon)) {
            Files.move(this.icon, this.pack.resolve(ICON));
        }
        BedrockPackArchive.write(
                this.pack,
                this.data,
                destination.toAbsolutePath().normalize(),
                this.protection,
                name,
                description,
                this.definitions.templates
        );
    }

    private void finishDefinitions() throws IOException {
        BedrockResourceSharing.share(this.pack, this.plans, this.definitions);
        Map<String, JsonObject> bundles = BedrockDefinitionBundler.bundle(this.pack, this.definitions, this.protection);
        if (this.protection) {
            BedrockAssetObfuscator.obfuscate(this.pack, this.data, bundles, this.definitions, this.plans);
        } else {
            this.plans.finishBlocks(this.data, Map.of(), Map.of(), Map.of());
        }
    }
}
