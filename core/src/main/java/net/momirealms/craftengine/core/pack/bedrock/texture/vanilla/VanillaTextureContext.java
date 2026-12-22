package net.momirealms.craftengine.core.pack.bedrock.texture.vanilla;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.pack.bedrock.texture.JavaTextureAnimation;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.MinecraftVersion;
import net.momirealms.craftengine.core.util.ResourcePackUtils;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

record VanillaTextureContext(JavaResourcePack pack, Path root, VanillaTextureWriter output, BedrockTextureRescaleSettings rescale) {

    boolean changedTexture(String source) {
        String path = ResourcePackUtils.vanillaTexturePath(source);
        return this.pack.hasCustomResource(path) || this.pack.hasCustomResource(path + ".mcmeta");
    }

    TextureData load(String source) throws IOException {
        return this.loadResource(ResourcePackUtils.vanillaTexturePath(source));
    }

    TextureData loadResource(String path) throws IOException {
        try (InputStream input = this.pack.openResource(path)) {
            if (input == null) {
                throw new IOException("Missing texture " + path);
            }
            BufferedImage image = ClientPngReader.read(input);
            if (image == null) {
                throw new IOException("Invalid PNG " + path);
            }
            return JavaTextureAnimation.read(image, this.pack.readResourceMetadata(path), this.pack.version().isAtOrAbove(MinecraftVersion.V1_21_11));
        }
    }

    void transform(String output, List<String> sources, Function<List<BufferedImage>, BufferedImage> transform) throws IOException {
        this.transform(output, sources, false, (images, settings) -> transform.apply(images));
    }

    void transform(String output, List<String> sources, boolean changed, BiFunction<List<BufferedImage>, BedrockTextureRescaleSettings, BufferedImage> transform) throws IOException {
        if (!changed) {
            for (String source : sources) {
                if (this.changedTexture(source)) {
                    changed = true;
                    break;
                }
            }
            if (!changed) {
                return;
            }
        }
        try {
            List<TextureData> inputs = new ObjectArrayList<>(sources.size());
            BedrockTextureRescaleSettings settings = this.rescale;
            for (String source : sources) {
                String path = ResourcePackUtils.vanillaTexturePath(source);
                inputs.add(this.loadResource(path));
                settings = settings.forSource(path);
            }
            this.output.writeFrames(String.join(", ", sources), VanillaTextureMappings.INSTANCE.target(output), inputs, settings, transform);
        } catch (VanillaTextureWriter.OutputException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            CraftEngine.instance().logger().warn("Skipping Bedrock vanilla texture " + output + ": " + exception.getMessage());
        }
    }
}
