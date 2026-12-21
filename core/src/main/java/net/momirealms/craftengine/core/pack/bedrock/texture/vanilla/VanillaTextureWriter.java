package net.momirealms.craftengine.core.pack.bedrock.texture.vanilla;

import com.google.gson.JsonArray;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.momirealms.craftengine.core.pack.bedrock.texture.BedrockFlipbookSettings;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureAnimation;
import net.momirealms.craftengine.core.pack.bedrock.texture.TextureData;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.MiscUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

final class VanillaTextureWriter {
    private final Path root;
    private final VanillaTextureRegistry textures;
    private final boolean convertUiTextures;
    private final BedrockFlipbookSettings flipbooks;

    VanillaTextureWriter(Path root, VanillaTextureRegistry textures, boolean convertUiTextures, BedrockFlipbookSettings flipbooks) {
        this.flipbooks = flipbooks;
        this.root = root;
        this.textures = textures;
        this.convertUiTextures = convertUiTextures;
    }

    boolean convertsUiTextures() {
        return this.convertUiTextures;
    }

    boolean needsMappedTexture(String path) {
        return (this.convertUiTextures || !path.startsWith("textures/ui/")) && !this.textures.contains(path);
    }

    void copyMappedTextures(String owner, List<BedrockTextureRule.Target> targets, int firstTarget, byte[] png) throws IOException {
        ClientPngReader.validateStructure(png);
        BufferedImage image = null;
        for (int index = firstTarget; index < targets.size(); index++) {
            BedrockTextureRule.Target target = targets.get(index);
            if (!this.needsMappedTexture(target.path())) {
                continue;
            }
            BedrockTextureRule.Tga tga = VanillaTextureMappings.INSTANCE.tga(target.path());
            if (tga != null) {
                if (image == null) {
                    image = ClientPngReader.read(new ByteArrayInputStream(png));
                    if (image == null) {
                        throw new IOException("Invalid PNG for " + target.path());
                    }
                }
                this.writeTga(tga.path(), image);
                if (!tga.keep()) {
                    this.textures.written(target.path(), owner);
                    continue;
                }
            }
            this.copyPng(target.path(), png);
            if (target.firstFrame() != null && this.textures.canWrite(target.firstFrame(), owner)) {
                this.copyPng(target.firstFrame(), png);
                this.textures.written(target.firstFrame(), owner);
            }
            this.textures.written(target.path(), owner);
            if (target.firstFrame() != null) {
                this.registerStaticFlipbook(target);
            }
        }
    }

    private void copyPng(String output, byte[] png) throws OutputException {
        try {
            Path path = this.root.resolve(output);
            Files.createDirectories(path.getParent());
            Files.write(path, png);
        } catch (IOException | RuntimeException exception) {
            throw new OutputException(output, exception);
        }
    }

    private void writeTga(String output, BufferedImage image) throws IOException {
        if (image.getWidth() > 65535 || image.getHeight() > 65535) {
            throw new IOException("TGA dimensions exceed 65535");
        }
        try {
            ImageUtils.writeTga(image, this.root.resolve(output));
        } catch (IOException | RuntimeException exception) {
            throw new OutputException(output, exception);
        }
    }

    private void writeImageFile(String output, BufferedImage image) throws IOException {
        BedrockTextureRule.Tga tga = VanillaTextureMappings.INSTANCE.tga(output);
        if (tga != null) {
            this.writeTga(tga.path(), image);
            if (!tga.keep()) {
                return;
            }
        }
        try {
            ImageUtils.writePng(image, this.root.resolve(output));
        } catch (IOException | RuntimeException exception) {
            throw new OutputException(output, exception);
        }
    }

    void writeMappedTexture(String owner, BedrockTextureRule.Target target, TextureData data) throws IOException {
        TextureAnimation animation = data.animation();
        if (animation == null || target.tiles().isEmpty() || animation.width() != animation.height()) {
            this.writeFrames(owner, target, List.of(data), List::getFirst);
            return;
        }
        BedrockFlipbookSettings.Layout layout;
        try {
            layout = this.flipbooks.layout(animation, target.path());
        } catch (BedrockFlipbookSettings.Oversized exception) {
            TranslationManager.warn("resource_pack.bedrock.flipbook.skipped", target.path(), exception.getMessage());
            return;
        }
        BufferedImage strip = layout.render(animation, 0xffffff);
        BufferedImage first = strip.getSubimage(0, 0, layout.frameSize(), layout.frameSize());
        if (this.writeAnimationImages(owner, target, strip, first)) {
            TextureAnimation.KeyFrames keys = layout.keys();
            this.registerFlipbook(target, target.animationPath(), layout.interval(), keys == null ? null : keys.sequence(layout.interval()),
                    keys != null && animation.interpolate());
            this.flipbooks.reportResize(target.path(), animation.width(), layout.frameSize());
        }
    }

    void writeFrames(String owner, BedrockTextureRule.Target target, List<TextureData> inputs, Function<List<BufferedImage>, BufferedImage> transform) throws IOException {
        // 先用各输入的静态图片或动画首帧合成，供静态输出和动画尺寸计算使用。
        List<BufferedImage> frames = new ObjectArrayList<>(inputs.size());
        int interval = 0;
        for (TextureData input : inputs) {
            frames.add(input.image());
            TextureAnimation animation = input.animation();
            if (animation != null) {
                // 采样间隔取最大公约数，覆盖每个输入的采样时刻；单位均为 tick。
                interval = MiscUtils.gcd(interval, animation.sampleInterval());
            }
        }
        BufferedImage first = transform.apply(frames);
        // interval 仍为 0 表示没有动画输入，只需写出一次合成结果。
        if (interval == 0) {
            if (this.writeImages(owner, target.path(), first, target.firstFrame(), first) && target.firstFrame() != null) {
                this.registerStaticFlipbook(target);
            }
            return;
        }
        // 没有等价的动画目标时不写入覆盖资源，保留客户端原有效果。
        if (target.tiles().isEmpty() || first.getWidth() != first.getHeight()) {
            throw new IOException("No compatible terrain flipbook target for animated texture " + target.path());
        }
        // 将一个完整周期按固定间隔采样，每张合成帧从上到下排成竖直条带。
        int originalSize = first.getHeight();
        long count = 1;
        int size;
        try {
            for (TextureData input : inputs) {
                TextureAnimation animation = input.animation();
                if (animation != null) {
                    int framesInCycle = animation.duration() / interval;
                    count = count / MiscUtils.gcd((int) count, framesInCycle) * framesInCycle;
                    if (count > this.flipbooks.maxSize()) {
                        throw new BedrockFlipbookSettings.Oversized(target.path(), originalSize, count, this.flipbooks.maxSize());
                    }
                }
            }
            size = this.flipbooks.frameSize(originalSize, count, target.path());
        } catch (BedrockFlipbookSettings.Oversized exception) {
            TranslationManager.warn("resource_pack.bedrock.flipbook.skipped", target.path(), exception.getMessage());
            return;
        }
        BufferedImage strip = new BufferedImage(size, Math.multiplyExact(size, (int) count), BufferedImage.TYPE_INT_ARGB);
        // 动画输入分配可重复写入的帧缓冲区；静态输入始终复用原图。
        TextureAnimation.Sampler[] samplers = new TextureAnimation.Sampler[inputs.size()];
        for (int index = 0; index < inputs.size(); index++) {
            TextureAnimation animation = inputs.get(index).animation();
            if (animation != null) {
                samplers[index] = animation.sampler();
                frames.set(index, new BufferedImage(animation.width(), animation.height(), BufferedImage.TYPE_INT_ARGB));
            }
        }
        for (int frame = 0; frame < count; frame++) {
            long tick = (long) frame * interval;
            for (int index = 0; index < inputs.size(); index++) {
                TextureAnimation.Sampler sampler = samplers[index];
                if (sampler != null) {
                    int localTick = (int) (tick % inputs.get(index).animation().duration());
                    sampler.render(localTick, 0xffffff, frames.get(index));
                }
            }
            BufferedImage image = transform.apply(frames);
            TextureAnimation.copyFrame(image, 0, 0, image.getWidth(), image.getHeight(), 0xffffff, strip, frame);
        }
        // 原版兼容路径沿用变换后的首帧；缩放时与动画条带使用相同的像素采样。
        BufferedImage firstFrame = size == originalSize ? first : strip.getSubimage(0, 0, size, size);
        if (this.writeAnimationImages(owner, target, strip, firstFrame)) {
            this.registerFlipbook(target, target.animationPath(), interval, null, false);
            this.flipbooks.reportResize(target.path(), originalSize, size);
        }
    }

    boolean writeImage(String owner, String output, BufferedImage image) throws IOException {
        return this.writeImages(owner, output, image, null, image);
    }

    private boolean writeImages(String owner, String output, BufferedImage image, @Nullable String firstPath, BufferedImage firstFrame) throws IOException {
        if (!this.textures.canWrite(output, owner)) {
            return false;
        }
        this.writeImageFile(output, image);
        // 动画条带和首帧都写入成功后，才让后续转换器跳过这个目标。
        if (firstPath != null && this.textures.canWrite(firstPath, owner)) {
            this.writeImageFile(firstPath, firstFrame);
            this.textures.written(firstPath, owner);
        }
        this.textures.written(output, owner);
        return true;
    }

    private boolean writeAnimationImages(String owner, BedrockTextureRule.Target target, BufferedImage strip, BufferedImage firstFrame) throws IOException {
        return this.writeImages(owner, target.animationPath(), strip, target.firstFramePath(), firstFrame);
    }

    static final class OutputException extends IOException {
        private OutputException(String output, Exception cause) {
            super("Failed to write Bedrock vanilla texture " + output, cause);
        }
    }

    private void registerStaticFlipbook(BedrockTextureRule.Target target) {
        JsonArray frames = new JsonArray(1);
        frames.add(0);
        this.registerFlipbook(target, target.path(), 1, frames, false);
    }

    private void registerFlipbook(BedrockTextureRule.Target target, String file, int interval, JsonArray frames, boolean blendFrames) {
        String path = file.substring(0, file.lastIndexOf('.'));
        for (BedrockTextureRule.Tile tile : target.tiles()) {
            this.textures.flipbook(tile.name(), tile.index(), path, interval, tile.replicate(), frames, blendFrames);
        }
    }
}
