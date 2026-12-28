package net.momirealms.craftengine.core.pack.bedrock.equipment;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockTextureRescaleSettings;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Step;
import net.momirealms.craftengine.core.util.PngOptimizer;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class BedrockEquipmentTexture {
    private final String path;
    private final Playback playback;

    private BedrockEquipmentTexture(String path, @Nullable Playback playback) {
        this.path = path;
        this.playback = playback;
    }

    static BedrockEquipmentTexture single(String path) {
        return new BedrockEquipmentTexture(path, null);
    }

    String path() {
        return this.path;
    }

    boolean animated() {
        return this.playback != null;
    }

    static BedrockEquipmentTexture writeFrames(Path root, String path, BedrockTextureRescaleSettings rescale, List<Frame> frames, List<Step> steps) throws IOException {
        Frame first = frames.get(steps.getFirst().frame());
        BufferedImage image = new BufferedImage(first.width(), first.height(), BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        // 每格只写出一次，按播放顺序编号。重复引用时复用编号，透明帧也必须保留。
        int[] indices = new int[frames.size()];
        int[] sequence = new int[steps.size()];
        int count = 0;
        Files.createDirectories(root.resolve(path).getParent());
        try (PngOptimizer.ArgbWriter writer = new PngOptimizer.ArgbWriter()) {
            for (int i = 0; i < steps.size(); i++) {
                int frame = steps.get(i).frame();
                if (indices[frame] == 0) {
                    frames.get(frame).copyTo(pixels, 0);
                    BufferedImage scaled = rescale.resize(image);
                    try (OutputStream output = Files.newOutputStream(root.resolve(framePath(path, count) + ".png"))) {
                        writer.write(output, scaled.getWidth(), scaled.getHeight(), scaled == image ? pixels : PngOptimizer.readPixels(scaled));
                    }
                    indices[frame] = ++count;
                }
                sequence[i] = indices[frame] - 1;
            }
        }
        return new BedrockEquipmentTexture(path, new Playback(count, sequence, frameIndex(steps)));
    }

    String bind(String alias, JsonObject textures, JsonObject controller) {
        textures.addProperty(alias, this.path);
        if (this.playback == null) {
            return "Texture." + alias;
        }
        JsonPrimitive[] references = new JsonPrimitive[this.playback.count()];
        references[0] = new JsonPrimitive("Texture." + alias);
        for (int i = 1; i < references.length; i++) {
            String name = framePath(alias, i);
            textures.addProperty(name, framePath(this.path, i));
            references[i] = new JsonPrimitive("Texture." + name);
        }
        JsonArray entries = new JsonArray(this.playback.sequence().length);
        for (int frame : this.playback.sequence()) {
            entries.add(references[frame]);
        }
        return ResourcePackUtils.selectBedrockResource(controller, "textures", "Array." + alias + "_frames", entries, this.playback.index());
    }

    private static String framePath(String name, int index) {
        return index == 0 ? name : name + "_frame_" + index;
    }

    private static String frameIndex(List<Step> steps) {
        String tick = "math.mod(query.life_time * 20, " + steps.getLast().end() + ")";
        int interval = steps.getFirst().end();
        for (int i = 1; i < steps.size(); i++) {
            if (steps.get(i).end() - steps.get(i - 1).end() != interval) {
                // 不等时长用累计结束时间二分，避免将长时间停留展开成逐刻的数组项。
                StringBuilder index = new StringBuilder();
                appendIndex(index, steps, tick, 0, steps.size());
                return index.toString();
            }
        }
        return "math.floor(" + tick + " / " + interval + ")";
    }

    private static void appendIndex(StringBuilder result, List<Step> steps, String tick, int start, int end) {
        if (start + 1 == end) {
            result.append(start);
            return;
        }
        int middle = (start + end) >>> 1;
        result.append('(').append(tick).append(" < ").append(steps.get(middle - 1).end()).append(" ? ");
        appendIndex(result, steps, tick, start, middle);
        result.append(" : ");
        appendIndex(result, steps, tick, middle, end);
        result.append(')');
    }

    private record Playback(int count, int[] sequence, String index) {
    }
}
