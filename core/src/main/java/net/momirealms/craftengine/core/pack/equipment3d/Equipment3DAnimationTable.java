package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAtlas.Quad;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAtlas.Region;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Animation;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Mask;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Step;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class Equipment3DAnimationTable {
    private static final int UNIFORM_DURATION = 1;
    private static final int SEQUENTIAL_FRAMES = 2;
    private static final int INTERPOLATE = 4;
    private static final int HEADER = 4;

    Equipment3DImage allocate(int width, int geometryHeight, List<Quad> faces, int glintHeight, int logicalWidth) {
        Map<Region, Integer> clips = new IdentityHashMap<>();
        List<Region> ordered = new ArrayList<>();
        int cursor = faces.size();
        int original = cursor;
        int rows = 0;
        for (Quad face : faces) {
            Region clip = face.clip();
            if (clip != null && clips.putIfAbsent(clip, cursor) == null) {
                ordered.add(clip);
                Sequence sequence = clip.animation();
                cursor += HEADER + sequence.steps.length + sequence.maskRows.length;
                original += 5 + sequence.animation.steps().size() + sequence.animation.frames().size() * 3;
                rows = Math.addExact(rows, Math.multiplyExact(sequence.count + sequence.masks.size(), clip.height()));
            }
        }

        int firstRow = geometryHeight + Math.ceilDiv(cursor, width);
        if (firstRow + rows > 16384 && width < 256) {
            // A long sequence can need more table rows than fit in a narrow texture.
            int texels = faces.size() * 12;
            geometryHeight += Math.ceilDiv(texels, 256) - Math.ceilDiv(texels, width);
            width = 256;
            firstRow = geometryHeight + Math.ceilDiv(cursor, width);
        }
        int start = Math.multiplyExact(width, geometryHeight);
        if (width > 16384 || rows > 16384 - firstRow || start + cursor > 0xffffff) {
            throw new IllegalArgumentException("The animation exceeds the shader's texture size or address limit");
        }

        int height = firstRow + rows;
        int[] pixels = new int[width * height];
        pixels[Equipment3DLayer.ANIMATION_POINTER] = start;
        for (int i = 0; i < faces.size(); i++) {
            Region clip = faces.get(i).clip();
            if (clip != null) {
                pixels[start + i] = start + clips.get(clip);
            }
        }
        // Glint projects the original full-size table, including unused source frames and separate masks.
        int glintRow = glintHeight + Math.ceilDiv(original, logicalWidth);
        Equipment3DImage image = new Equipment3DImage(width, height, pixels);
        for (Region clip : ordered) {
            Sequence sequence = clip.animation();
            sequence.write(image, start + clips.get(clip), clip, firstRow, glintRow);
            firstRow += (sequence.count + sequence.masks.size()) * clip.height();
            glintRow += sequence.logicalFrames * clip.height();
        }
        pixels[Equipment3DLayer.GLINT_HEIGHT] = glintRow;
        return image;
    }

    // Prepared once per source texture. Every layer lays the used frames out in first-playback order.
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
            int logical = 0;
            int repeating = (emission != null && emission.size() > 1 ? 1 : 0) + (tint != null && tint != emission && tint.size() > 1 ? 1 : 0);
            int initial = (emission == null ? 0 : 1) + (tint == null || tint == emission ? 0 : 1);
            int mask = 0;
            for (int i = 0; i < this.count; i++) {
                if (i == 0 || repeating != 0) {
                    int source = this.frame(i);
                    Mask merged = new Mask(frameAt(emission, source), frameAt(tint, source));
                    mask = 0;
                    if (!merged.empty()) {
                        Integer previous = unique.putIfAbsent(merged, this.masks.size() + 1);
                        if (previous == null) {
                            this.masks.add(merged);
                            mask = this.masks.size();
                        } else {
                            mask = previous;
                        }
                    }
                }
                this.maskRows[i] = logical << 16 | mask;
                logical += 1 + (i == 0 ? initial : repeating);
            }
            this.logicalFrames = logical;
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
            // The virtual glint atlas can be taller than 65535 rows. Frame offsets stay below 3 * 16384.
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
