package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Step;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAtlas.Quad;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAtlas.Region;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Animation;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Mask;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class Equipment3DAnimationTable {
    private static final int UNIFORM_DURATION = 1;
    private static final int SEQUENTIAL_FRAMES = 2;
    private static final int INTERPOLATE = 4;
    private static final int HEADER = 4;

    Equipment3DImage allocate(int width, int geometryHeight, List<Quad> faces, int glintHeight, int logicalWidth) {
        // 表头为每个面预留一个指针，引用同一贴图区域的面共用一份动画序列
        Map<Region, Integer> clipOffsets = new IdentityHashMap<>();
        List<Region> ordered = new ArrayList<>();
        int tableTexels = faces.size();
        int glintTableTexels = tableTexels;
        int frameRows = 0;
        for (Quad face : faces) {
            Region clip = face.clip();
            if (clip != null && clipOffsets.putIfAbsent(clip, tableTexels) == null) {
                ordered.add(clip);
                Sequence sequence = clip.animation();
                tableTexels += HEADER + sequence.steps.length + sequence.maskRows.length;
                // 附魔光效按原始表布局投影，未播放的源帧和独立遮罩也要计入偏移
                glintTableTexels += 5 + sequence.animation.steps().size() + sequence.animation.frames().size() * 3;
                frameRows = Math.addExact(frameRows, Math.multiplyExact(sequence.count + sequence.masks.size(), clip.height()));
            }
        }

        int firstRow = geometryHeight + Math.ceilDiv(tableTexels, width);
        if (firstRow + frameRows > 16384 && width < 256) {
            // 长序列在窄贴图中可能超出高度上限，增宽后重新计算顶点和动画表的行数
            int vertexTexels = faces.size() * 12;
            geometryHeight += Math.ceilDiv(vertexTexels, 256) - Math.ceilDiv(vertexTexels, width);
            width = 256;
            firstRow = geometryHeight + Math.ceilDiv(tableTexels, width);
        }
        int tableStart = Math.multiplyExact(width, geometryHeight);
        if (width > 16384 || frameRows > 16384 - firstRow || tableStart + tableTexels > 0xffffff) {
            throw new IllegalArgumentException("The animation exceeds the shader's texture size or address limit");
        }

        int height = firstRow + frameRows;
        int[] pixels = new int[width * height];
        pixels[Equipment3DLayer.ANIMATION_POINTER] = tableStart;
        for (int i = 0; i < faces.size(); i++) {
            Region clip = faces.get(i).clip();
            if (clip != null) {
                pixels[tableStart + i] = tableStart + clipOffsets.get(clip);
            }
        }
        int glintRow = glintHeight + Math.ceilDiv(glintTableTexels, logicalWidth);
        Equipment3DImage image = new Equipment3DImage(width, height, pixels);
        for (Region clip : ordered) {
            Sequence sequence = clip.animation();
            sequence.write(image, tableStart + clipOffsets.get(clip), clip, firstRow, glintRow);
            firstRow += (sequence.count + sequence.masks.size()) * clip.height();
            glintRow += sequence.logicalFrames * clip.height();
        }
        pixels[Equipment3DLayer.GLINT_HEIGHT] = glintRow;
        return image;
    }

    // 每张源贴图只解析一次播放序列，各层按帧首次出现的顺序写入实际用到的帧
    static final class Sequence {
        private static final int[] EMPTY = new int[0];
        private final Animation animation;
        private final int flags;
        private final int count;
        private final int[] source;
        private final int[] steps;
        private final int[] maskRows;
        private final List<Mask> masks;
        private final int logicalFrames;

        Sequence(Animation animation) {
            this.animation = animation;
            int length = animation.steps().size();
            int duration = animation.steps().getFirst().end();
            boolean uniform = true;
            boolean ordered = true;
            for (int i = 0; i < length; i++) {
                Step step = animation.steps().get(i);
                uniform &= step.end() == (i + 1) * duration;
                ordered &= step.frame() == i;
            }
            // 源帧到贴图帧的映射从 1 开始编号，0 表示该帧尚未分配位置
            int[] indices = ordered ? EMPTY : new int[animation.frames().size()];
            this.source = ordered ? EMPTY : new int[length];
            int used = 0;
            if (!ordered) {
                for (Step step : animation.steps()) {
                    if (indices[step.frame()] == 0) {
                        this.source[used] = step.frame();
                        indices[step.frame()] = ++used;
                    }
                }
            }
            this.count = ordered ? length : used;
            boolean sequential = this.count == length;
            this.flags = (uniform ? UNIFORM_DURATION : 0) | (sequential ? SEQUENTIAL_FRAMES : 0) | (animation.interpolate() ? INTERPOLATE : 0);
            // 帧时长相同且没有重复帧时，着色器可以从播放时间直接算出帧号
            this.steps = uniform && sequential ? EMPTY : new int[length];
            for (int i = 0; i < this.steps.length; i++) {
                Step step = animation.steps().get(i);
                this.steps[i] = pair(sequential ? i : indices[step.frame()] - 1, step.end());
            }

            List<Frame> emission = animation.emissive();
            List<Frame> tint = animation.tint();
            if (emission == null && tint == null) {
                this.maskRows = EMPTY;
                this.masks = List.of();
                this.logicalFrames = this.count;
                return;
            }
            this.maskRows = new int[this.count];
            this.masks = new ArrayList<>();
            Map<Mask, Integer> unique = new HashMap<>();
            int logicalFrame = 0;
            int animatedMasks = (emission != null && emission.size() > 1 ? 1 : 0) + (tint != null && tint != emission && tint.size() > 1 ? 1 : 0);
            int initialMasks = (emission == null ? 0 : 1) + (tint == null || tint == emission ? 0 : 1);
            int maskIndex = 0;
            for (int i = 0; i < this.count; i++) {
                if (i == 0 || animatedMasks != 0) {
                    int source = this.frame(i);
                    Mask merged = new Mask(frameAt(emission, source), frameAt(tint, source));
                    maskIndex = 0;
                    if (!merged.empty()) {
                        Integer previous = unique.putIfAbsent(merged, this.masks.size() + 1);
                        if (previous == null) {
                            this.masks.add(merged);
                            maskIndex = this.masks.size();
                        } else {
                            maskIndex = previous;
                        }
                    }
                }
                // 高 16 位保留附魔光效的逻辑帧偏移，低 16 位指向去重后的遮罩，0 表示无遮罩
                this.maskRows[i] = logicalFrame << 16 | maskIndex;
                logicalFrame += 1 + (i == 0 ? initialMasks : animatedMasks);
            }
            this.logicalFrames = logicalFrame;
        }

        private int frame(int index) {
            return this.source.length == 0 ? index : this.source[index];
        }

        @Nullable
        private static Frame frameAt(@Nullable List<Frame> frames, int source) {
            return frames == null ? null : frames.get(frames.size() == 1 ? 0 : source);
        }

        private void write(Equipment3DImage image, int top, Region clip, int firstRow, int glintRow) {
            int[] pixels = image.pixels();
            int height = clip.height();
            int masks = this.maskRows.length == 0 ? 0 : top + HEADER + this.steps.length;
            pixels[top] = pair(height, clip.top());
            pixels[top + 1] = pair(glintRow, firstRow);
            pixels[top + 2] = pair(this.animation.duration(), this.animation.steps().size());
            // 附魔光效的起始行可能超过 65535，将高位存进标志字节的空闲位，各帧的相对行偏移仍可用 16 位表示
            pixels[top + 3] = (this.flags | (glintRow >>> 16) << 3) << 24 | masks;
            System.arraycopy(this.steps, 0, pixels, top + HEADER, this.steps.length);

            int maskStart = firstRow + this.count * height;
            for (int i = 0; i < this.count; i++) {
                this.animation.frames().get(this.frame(i)).copyFlipped(pixels, image.width(), firstRow + i * height);
                if (masks != 0) {
                    int address = this.maskRows[i];
                    int index = address & 65535;
                    int row = index == 0 ? 0 : maskStart + (index - 1) * height;
                    pixels[masks + i] = pair((address >>> 16) * height, row);
                }
            }
            for (int i = 0; i < this.masks.size(); i++) {
                this.masks.get(i).copyTo(pixels, image.width(), maskStart + i * height);
            }
        }
    }

    private static int pair(int first, int second) {
        return Integer.rotateRight(first << 16 | second, 8);
    }
}
