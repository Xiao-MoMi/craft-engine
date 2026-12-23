package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.BedrockPackMetadata;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class BedrockPackOutput {
    private final Path pack;
    private final Path data;
    private final boolean protection;
    private final BedrockDefinitionIndex definitions = new BedrockDefinitionIndex();
    private final BedrockRegistrationPlans plans = new BedrockRegistrationPlans(this.definitions.templates);
    private byte[] mainIcon;

    public BedrockPackOutput(FileSystem fileSystem, boolean protection) {
        this.pack = fileSystem.getPath("bedrock").toAbsolutePath();
        this.data = fileSystem.getPath("extension-data").toAbsolutePath();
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

    public void writePackSettings(JavaResourcePack resources, Config.BedrockPack main, Config.BedrockPack shared, Config.BedrockPack viewer) throws IOException {
        Path mainPath = main.icon();
        Path sharedPath = shared.icon();
        byte[] defaultIcon = null;
        if (mainPath == null || sharedPath == null) {
            try (InputStream input = resources.openCustomResource("pack.png")) {
                if (input != null) {
                    defaultIcon = input.readAllBytes();
                }
            }
        }
        this.mainIcon = readIcon(mainPath, defaultIcon);
        Files.createDirectories(this.data.resolve(BedrockPackLayout.SHARED_PACK).getParent());
        this.writeAddon(BedrockPackLayout.SHARED_PACK, BedrockPackLayout.SHARED_PACK_ICON, shared.metadata(), readIcon(sharedPath, defaultIcon));
        this.writeAddon(BedrockPackLayout.VIEWER_PACK, BedrockPackLayout.VIEWER_PACK_ICON, viewer.metadata(), readIcon(viewer.icon(), null));
    }

    private void writeAddon(String file, String iconFile, BedrockPackMetadata metadata, byte @Nullable [] icon) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("name", metadata.name());
        json.addProperty("description", metadata.description());
        GsonHelper.writeJsonFile(json, this.data.resolve(file));
        if (icon != null) {
            Files.write(this.data.resolve(iconFile), icon);
        }
    }

    @Nullable
    private static byte[] readIcon(@Nullable Path override, byte @Nullable [] fallback) throws IOException {
        if (override == null) {
            return fallback;
        }
        try {
            byte[] icon = Files.readAllBytes(override);
            ClientPngReader.validateStructure(icon);
            return icon;
        } catch (IOException exception) {
            throw new IOException("Failed to read Bedrock pack icon " + override, exception);
        }
    }

    public void finish(Path destination, String name, String description) throws IOException {
        this.finishDefinitions();
        if (this.mainIcon != null) {
            Files.write(this.pack.resolve(BedrockPackLayout.PACK_ICON), this.mainIcon);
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
        JsonArray partitions = this.plans.displayPartitions().routes();
        if (!partitions.isEmpty()) {
            Path path = this.data.resolve(BedrockPackLayout.MODEL_DISPLAYS);
            JsonObject displays = GsonHelper.readJsonObjectFromFile(path);
            displays.add(BedrockPackLayout.DISPLAY_PARTITIONS, partitions);
            GsonHelper.writeJsonFile(displays, path);
        }
        Map<String, JsonObject> bundles = BedrockDefinitionBundler.bundle(this.pack, this.definitions, this.protection);
        if (this.protection) {
            BedrockAssetObfuscator.obfuscate(this.pack, this.data, bundles, this.definitions, this.plans);
        } else {
            this.plans.finishBlocks(this.data, Map.of(), Map.of(), Map.of());
            this.plans.finishItems(this.data, Map.of(), Map.of(), Map.of());
        }
        Path headDisplay = this.pack.resolve("entity/item_display_head.entity.json");
        if (Files.exists(headDisplay)) {
            Files.move(headDisplay, this.data.resolve(BedrockPackLayout.DISPLAY_HEADS));
        }
    }
}
