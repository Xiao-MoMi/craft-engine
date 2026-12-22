package net.momirealms.craftengine.core.pack.bedrock.texture;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.core.util.FileUtils;
import net.momirealms.craftengine.core.util.HashUtils;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class BedrockItemTextures {
    private final Path root;
    private final byte[] comparisonBuffer = new byte[8192];
    private final Map<TextureData, Map<Integer, List<Frame>>> frames = new WeakHashMap<>();
    private final Map<Key, String> dyedMasks = new HashMap<>();
    private String transparentIcon;

    public BedrockItemTextures(Path root) {
        this.root = root;
    }

    public String write(BedrockTexture texture) throws IOException {
        return texture.reference() == null ? this.writePng(texture.image()) : texture.reference();
    }

    public String transparentIcon() throws IOException {
        if (this.transparentIcon == null) {
            this.transparentIcon = this.writePng(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));
        }
        return this.transparentIcon;
    }

    public String writePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageUtils.writePng(image, output);
        return this.store(output.toByteArray(), ".png");
    }

    public String writeDyedIcon(Key item, BufferedImage normal, BufferedImage mask) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageUtils.writeTga(mask, output);
        String maskPath = this.store(output.toByteArray(), ".tga") + ".tga";
        String normalPath = this.writePng(normal);
        this.dyedMasks.put(item, maskPath);
        return normalPath;
    }

    public String dyedMask(Key item) {
        return this.dyedMasks.get(item);
    }

    private String store(byte[] encoded, String extension) throws IOException {
        String base = BedrockPackLayout.CRAFTENGINE_TEXTURES + "/shared/" + HashUtils.sha1(encoded);
        String path = base;
        Path file = this.root.resolve(path + extension);
        for (int collision = 1; Files.exists(file); collision++) {
            if (Files.size(file) == encoded.length && FileUtils.regionEquals(file, 0, encoded, this.comparisonBuffer)) {
                return path;
            }
            path = base + '_' + collision;
            file = this.root.resolve(path + extension);
        }
        Files.createDirectories(file.getParent());
        Files.createFile(file);
        try {
            Files.write(file, encoded);
        } catch (IOException e) {
            Files.deleteIfExists(file);
            throw e;
        }
        return path;
    }

    public String staticPath(TextureData data, int color) throws IOException {
        return this.frames(data, color).getFirst().path();
    }

    public JsonArray writeFrames(TextureData data, int color, String name, JsonObject textures) throws IOException {
        return bind(this.frames(data, color), name, textures, data.animation() != null);
    }

    private List<Frame> frames(TextureData data, int color) throws IOException {
        Map<Integer, List<Frame>> colors = this.frames.computeIfAbsent(data, ignored -> new Int2ObjectOpenHashMap<>());
        List<Frame> samples = colors.get(color);
        if (samples == null) {
            samples = render(data, color, (texture, suffix) -> this.write(texture));
            colors.put(color, samples);
        }
        return samples;
    }

    public static JsonArray writeFrames(
            TextureData data,
            int color,
            String name,
            String path,
            JsonObject textures,
            Path root
    ) throws IOException {
        return bind(render(data, color, (texture, suffix) -> texture.write(root, path + suffix)), name, textures, data.animation() != null);
    }

    private static List<Frame> render(TextureData data, int color, FrameWriter writer) throws IOException {
        TextureAnimation animation = data.animation();
        if (animation == null) {
            return List.of(new Frame(0, writer.write(data.staticTexture(color), "")));
        }
        List<Frame> frames = new ArrayList<>(animation.duration() / animation.sampleInterval());
        if (animation.interpolate()) {
            animation.forEachFrame(color, (index, image) -> frames.add(new Frame(index, writer.write(new BedrockTexture(image), "_frame_" + index))));
        } else {
            Map<Integer, Frame> aliases = new Int2ObjectOpenHashMap<>();
            TextureAnimation.Sampler sampler = animation.sampler();
            BufferedImage image = new BufferedImage(animation.width(), animation.height(), BufferedImage.TYPE_INT_ARGB);
            int tick = 0;
            int interval = animation.sampleInterval();
            for (TextureAnimation.Frame frame : animation.frames()) {
                Frame alias = aliases.get(frame.index());
                if (alias == null) {
                    sampler.render(tick, color, image);
                    int index = frames.size();
                    alias = new Frame(index, writer.write(new BedrockTexture(image), "_frame_" + index));
                    aliases.put(frame.index(), alias);
                }
                for (int i = 0; i < frame.time() / interval; i++) {
                    frames.add(alias);
                }
                tick += frame.time();
            }
        }
        return frames;
    }

    private static JsonArray bind(List<Frame> samples, String name, JsonObject textures, boolean animated) {
        JsonArray frames = new JsonArray(samples.size());
        for (int i = 0; i < samples.size(); i++) {
            Frame frame = samples.get(i);
            if (frame.firstSample() == i) {
                String alias = animated ? name + "_frame_" + i : name;
                textures.addProperty(alias, frame.path());
                frames.add(new JsonPrimitive("Texture." + alias));
            } else {
                frames.add(frames.get(frame.firstSample()));
            }
        }
        return frames;
    }

    private record Frame(int firstSample, String path) {
    }

    @FunctionalInterface
    private interface FrameWriter {
        String write(BedrockTexture texture, String suffix) throws IOException;
    }
}
