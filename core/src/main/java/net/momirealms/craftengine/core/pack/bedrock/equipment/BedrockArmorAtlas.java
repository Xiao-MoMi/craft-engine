package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Step;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DImage;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.FaceDef;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Texture;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.vector;
import static net.momirealms.craftengine.core.util.GsonHelper.getAsInt;

final class BedrockArmorAtlas {
    private final Equipment3DImage image;
    private final Placement[] placements;
    private final Animation animation;

    private BedrockArmorAtlas(@Nullable Equipment3DImage image, Placement[] placements, @Nullable Animation animation) {
        this.image = image;
        this.placements = placements;
        this.animation = animation;
    }

    static List<BedrockArmorAtlas> create(Equipment3DModel model) throws IOException {
        int size = model.textures().size();
        BitSet used = new BitSet(size);
        for (Equipment3DModel.Cube cube : model.cubes()) {
            for (FaceDef face : cube.faces().values()) {
                used.set(face.texture());
            }
        }
        Frame[] frames = new Frame[size];
        Placement[] placements = new Placement[size];
        List<BedrockArmorAtlas> atlases = new ArrayList<>();
        int width = 0;
        int height = 0;
        for (int i = used.nextSetBit(0); i >= 0; i = used.nextSetBit(i + 1)) {
            Texture texture = model.textures().get(i);
            if (texture.source() == null || texture.source().isBlank() || !texture.isBase()) {
                continue;
            }
            if (texture.uvWidth() <= 0 || texture.uvHeight() <= 0) {
                throw new IOException("Invalid UV dimensions for equipment texture " + texture.name());
            }
            Equipment3DImage source = Equipment3DImage.decode(texture.source());
            Frame frame;
            if (texture.mcmeta() != null && texture.mcmeta().get("animation") instanceof JsonObject config) {
                try {
                    List<Frame> cells = Equipment3DAnimation.animationFrames(source, config, texture.name());
                    List<Step> steps = Equipment3DAnimation.parseSteps(config, cells.size(), texture.name());
                    frame = cells.get(steps.getFirst().frame());
                    if (changesFrame(steps)) {
                        // 每个动画独立播放，静态图集和其他动画都不需要随它复制。
                        Animation animation = new Animation(i, cells, steps);
                        atlases.add(new BedrockArmorAtlas(null, new Placement[]{placement(0, frame, texture)}, animation));
                        continue;
                    }
                } catch (IllegalArgumentException exception) {
                    TranslationManager.warn("resource_pack.bedrock.equipment_animation_fallback", texture.name(), exception.getMessage());
                    frame = firstFrame(source, texture);
                }
            } else {
                frame = new Frame(source);
            }
            frames[i] = frame;
            placements[i] = placement(height, frame, texture);
            width = Math.max(width, frame.width());
            height = Math.addExact(height, frame.height());
        }
        if (width == 0) {
            return atlases;
        }

        atlases.addFirst(new BedrockArmorAtlas(combine(frames, placements, width, height), placements, null));
        return atlases;
    }

    private static Equipment3DImage combine(Frame[] frames, Placement[] placements, int width, int height) {
        for (Frame frame : frames) {
            if (frame != null && frame.height() == height) {
                return frame.snapshot();
            }
        }
        int[] pixels = new int[Math.multiplyExact(width, height)];
        for (int i = 0; i < frames.length; i++) {
            Frame frame = frames[i];
            if (frame == null) {
                continue;
            }
            int offset = placements[i].top() * width;
            if (frame.width() == width) {
                frame.copyTo(pixels, offset);
            } else {
                for (int y = 0; y < frame.height(); y++) {
                    System.arraycopy(frame.source().pixels(), frame.offset() + y * frame.source().width(), pixels, offset + y * width, frame.width());
                }
            }
        }
        return new Equipment3DImage(width, height, pixels);
    }

    private static Placement placement(int top, Frame frame, Texture texture) {
        return new Placement(top, (double) frame.width() / texture.uvWidth(), (double) frame.height() / texture.uvHeight());
    }

    private static boolean changesFrame(List<Step> steps) {
        int first = steps.getFirst().frame();
        for (int i = 1; i < steps.size(); i++) {
            if (steps.get(i).frame() != first) {
                return true;
            }
        }
        return false;
    }

    static int[] layers(List<BedrockArmorAtlas> atlases, int textureCount) {
        int[] layers = new int[textureCount];
        Arrays.fill(layers, -1);
        for (int layer = 0; layer < atlases.size(); layer++) {
            BedrockArmorAtlas atlas = atlases.get(layer);
            if (atlas.animation != null) {
                layers[atlas.animation.texture()] = layer;
                continue;
            }
            for (int i = 0; i < atlas.placements.length; i++) {
                if (atlas.placements[i] != null) {
                    layers[i] = layer;
                }
            }
        }
        return layers;
    }

    static Frame firstFrame(Equipment3DImage image, Texture texture) {
        if (texture.mcmeta() == null || !(texture.mcmeta().get("animation") instanceof JsonObject animation)) {
            return new Frame(image);
        }
        int size = Math.min(image.width(), image.height());
        int width = getAsInt(animation.get("width"), animation.has("height") ? image.width() : size);
        int height = getAsInt(animation.get("height"), animation.has("width") ? image.height() : size);
        if (width <= 0 || height <= 0 || image.width() % width != 0 || image.height() % height != 0) {
            return new Frame(image);
        }
        int columns = image.width() / width;
        int count = columns * (image.height() / height);
        // A static snapshot follows the playback order, including a single explicitly selected frame.
        if (animation.get("frames") instanceof JsonArray frames) {
            int defaultTime = getAsInt(animation.get("frametime"), 1);
            for (JsonElement entry : frames) {
                int time = defaultTime;
                if (entry instanceof JsonObject timed) {
                    time = getAsInt(timed.get("time"), defaultTime);
                    entry = timed.get("index");
                }
                if (time <= 0 || !(entry instanceof JsonPrimitive number) || !number.isNumber()) {
                    continue;
                }
                int index = number.getAsInt();
                if (index >= 0 && index < count && index == number.getAsDouble()) {
                    int offset = index / columns * height * image.width() + index % columns * width;
                    return new Frame(image, offset, width, height);
                }
            }
        }
        return new Frame(image, 0, width, height);
    }

    int width() {
        return this.animation == null ? this.image.width() : this.animation.frames().getFirst().width();
    }

    int height() {
        return this.animation == null ? this.image.height() : this.animation.frames().getFirst().height();
    }

    BedrockEquipmentTexture write(Path root, String path, BedrockTextureRescaleSettings rescale) throws IOException {
        if (this.animation != null) {
            return BedrockEquipmentTexture.writeFrames(root, path, rescale, this.animation.frames(), this.animation.steps());
        }
        Path file = root.resolve(path + ".png");
        int longest = Math.max(this.image.width(), this.image.height());
        if (rescale.targetSize(longest) == longest) {
            this.image.write(file);
        } else {
            BufferedImage original = new BufferedImage(this.image.width(), this.image.height(), BufferedImage.TYPE_INT_ARGB);
            original.getRaster().setDataElements(0, 0, this.image.width(), this.image.height(), this.image.pixels());
            ImageUtils.writePng(rescale.resize(original), file);
        }
        return BedrockEquipmentTexture.single(path);
    }

    JsonObject face(String direction, FaceDef face) {
        Placement placement = this.placements[this.animation == null ? face.texture() : 0];
        double[] uv = face.uv();
        int start = direction.equals("up") || direction.equals("down") ? 2 : 0;
        int end = 2 - start;
        JsonObject result = new JsonObject();
        result.add("uv", vector(uv[start] * placement.scaleX(), uv[start + 1] * placement.scaleY() + placement.top()));
        result.add("uv_size", vector((uv[end] - uv[start]) * placement.scaleX(), (uv[end + 1] - uv[start + 1]) * placement.scaleY()));
        int quarterTurns = (Math.floorMod(face.rotation(), 360) + 89) / 90;
        int rotation = (quarterTurns & 3) * 90;
        if (rotation != 0) {
            result.addProperty("uv_rotation", rotation);
        }
        return result;
    }

    private record Placement(int top, double scaleX, double scaleY) {
    }

    private record Animation(int texture, List<Frame> frames, List<Step> steps) {
    }
}
