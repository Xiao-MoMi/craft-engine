package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Step;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

record Equipment3DCemSkin(String name, int width, int height, Placement[] placements) {
    static final String CEM_DIRECTORY = "assets/minecraft/emf/cem";

    record Placement(int top, double scaleX, double scaleY, int emissiveIndex) {
    }

    @Nullable
    static Equipment3DCemSkin write(Path pack, Path root, Equipment3DModel model, Key modelId, Equipment3DTextures textures) throws IOException {
        BitSet indices = new BitSet();
        for (Equipment3DModel.Cube cube : model.cubes()) {
            for (Equipment3DModel.FaceDef face : cube.faces().values()) {
                indices.set(face.texture());
            }
        }
        int width = 0;
        int height = 0;
        // 将模型用到的基础贴图纵向拼接，记录每张贴图的起始行和 UV 缩放比例
        Placement[] placements = new Placement[model.textures().size()];
        for (int i = indices.nextSetBit(0); i >= 0; i = indices.nextSetBit(i + 1)) {
            Equipment3DImage image = textures.snapshot(i);
            Equipment3DModel.Texture texture = model.textures().get(i);
            if (image == null || !Equipment3DTextures.isBase(texture.name())) {
                continue;
            }
            placements[i] = new Placement(height, (double) image.width() / texture.uvWidth(), (double) image.height() / texture.uvHeight(), textures.emissiveIndex(i));
            width = Math.max(width, image.width());
            height = Math.addExact(height, image.height());
        }
        if (width == 0) {
            return null;
        }
        String name = modelId.namespace() + "_" + modelId.value() + "_skin";
        Equipment3DCemSkin skin = new Equipment3DCemSkin(name, width, height, placements);
        skin.writeImages(pack, root, modelId.namespace(), textures);
        return skin;
    }

    private void writeImages(Path pack, Path root, String namespace, Equipment3DTextures textures) throws IOException {
        int[] pixels = new int[Math.multiplyExact(this.width, this.height)];
        boolean hasMask = false;
        for (int i = 0; i < this.placements.length; i++) {
            Placement placement = this.placements[i];
            if (placement == null) {
                continue;
            }
            Equipment3DImage image = textures.snapshot(i);
            int top = placement.top();
            for (int y = 0; y < image.height(); y++) {
                System.arraycopy(image.pixels(), y * image.width(), pixels, (top + y) * this.width, image.width());
            }
            Equipment3DTextures.Animation animation = textures.animation(i);
            if (animation != null) {
                String stem = "optifine/anim/equipment3d/" + this.name + "/" + i;
                this.writeAnimation(root, Key.of(namespace, stem), animation, top);
            }
            hasMask |= placement.emissiveIndex() >= 0;
        }
        Path directory = root.resolve(CEM_DIRECTORY);
        Equipment3DImage skin = new Equipment3DImage(this.width, this.height, pixels);
        skin.write(directory.resolve(this.name + ".png"));
        if (!hasMask) {
            return;
        }
        // 基础贴图已写入文件，复用同一像素数组生成与它对齐的自发光贴图
        Arrays.fill(pixels, 0);
        boolean hasEmission = false;
        for (int i = 0; i < this.placements.length; i++) {
            Placement placement = this.placements[i];
            if (placement == null || placement.emissiveIndex() < 0) {
                continue;
            }
            // 即使首帧没有发光像素，也要为 ETF 生成 _e 贴图，供后续动画帧更新
            Equipment3DTextures.Animation animation = textures.animation(i);
            boolean animated = animation != null && animation.emissive() != null;
            hasEmission |= this.copyEmission(textures.snapshot(i), textures.snapshot(placement.emissiveIndex()), pixels, placement.top(), animated) || animated;
        }
        if (hasEmission) {
            skin.write(directory.resolve(this.name + "_e.png"));
            String path = "assets/minecraft/optifine/emissive.properties";
            Path properties = root.resolve(path);
            if (!Files.exists(properties) && !Files.exists(pack.resolve(path))) {
                Files.createDirectories(properties.getParent());
                Files.writeString(properties, "suffix.emissive=_e\n");
            }
        }
    }

    private boolean copyEmission(Equipment3DImage image, Equipment3DImage mask, int[] target, int top, boolean animated) {
        int w = Math.min(image.width(), mask.width());
        int h = Math.min(image.height(), mask.height());
        boolean visible = false;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int color = image.pixels()[y * image.width() + x];
                if (mask.pixels()[y * mask.width() + x] >>> 24 != 0 && (!animated || color >>> 24 != 0)) {
                    target[(top + y) * this.width + x] = animated ? color : color | 0xff000000;
                    visible = true;
                }
            }
        }
        return visible;
    }

    private void writeAnimation(Path root, Key stem, Equipment3DTextures.Animation animation, int top) throws IOException {
        // Animatica 默认会逐行播放源图中的所有帧，因此只按首次出现的顺序保留播放序列用到的帧
        int[] rows = new int[animation.frames().size()];
        Arrays.fill(rows, -1);
        int count = 0;
        int previousEnd = 0;
        boolean ordered = true;
        StringBuilder sequence = new StringBuilder();
        for (int i = 0; i < animation.steps().size(); i++) {
            Step step = animation.steps().get(i);
            if (rows[step.frame()] == -1) {
                ordered &= step.frame() == count;
                rows[step.frame()] = count++;
            }
            sequence.append("tile.").append(i).append('=').append(rows[step.frame()]).append('\n');
            sequence.append("duration.").append(i).append('=').append(step.end() - previousEnd).append('\n');
            previousEnd = step.end();
        }
        Frame first = animation.frames().getFirst();
        String properties = "x=0\ny=" + top + "\nw=" + first.width() + "\nh=" + first.height()
                + "\ninterpolate=" + animation.interpolate() + "\nduration=1\n" + sequence;
        List<Frame> masks = animation.emissive();
        // 原图已按所需顺序纵向排列且无需处理自发光遮罩时，直接使用原图
        if (masks == null && ordered && count == rows.length && first.width() == first.source().width()) {
            this.writeTrack(root, stem, first.source(), properties, "");
            return;
        }
        int size = first.width() * first.height();
        int[] pixels = new int[Math.multiplyExact(size, count)];
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] >= 0) {
                animation.frames().get(i).copyTo(pixels, rows[i] * size);
            }
        }
        Equipment3DImage strip = new Equipment3DImage(first.width(), first.height() * count, pixels);
        this.writeTrack(root, stem, strip, properties, "");
        if (masks != null) {
            // 单帧遮罩由所有帧共用，多帧遮罩按原始帧号取出，写到重排后的对应位置
            for (int i = 0; i < rows.length; i++) {
                if (rows[i] >= 0) {
                    applyMask(masks.get(masks.size() == 1 ? 0 : i), pixels, rows[i] * size);
                }
            }
            this.writeTrack(root, stem, strip, properties, "_e");
        }
    }

    private static void applyMask(Frame mask, int[] pixels, int offset) {
        int[] source = mask.source().pixels();
        for (int y = 0; y < mask.height(); y++) {
            int row = mask.offset() + y * mask.source().width();
            for (int x = 0; x < mask.width(); x++) {
                if (source[row + x] >>> 24 == 0 || pixels[offset] >>> 24 == 0) {
                    pixels[offset] = 0;
                }
                offset++;
            }
        }
    }

    private void writeTrack(Path root, Key stem, Equipment3DImage strip, String properties, String suffix) throws IOException {
        Path directory = root.resolve("assets").resolve(stem.namespace());
        strip.write(directory.resolve(stem.value() + suffix + ".png"));
        String from = "from=" + stem.asString() + suffix + ".png\n";
        String to = "to=minecraft:emf/cem/" + this.name + suffix + ".png\n";
        Files.writeString(directory.resolve(stem.value() + suffix + ".properties"), from + to + properties);
    }
}
