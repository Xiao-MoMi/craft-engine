package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Face;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Mask;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Equipment3DAtlas {
    final int width;
    final int height;
    private final List<Plane> images = new ArrayList<>();
    private final Map<Integer, List<Quad>> parts = new HashMap<>();

    Equipment3DAtlas(Equipment3DTextures textures, List<Face> faces) {
        BitSet used = textures.prepare(faces);
        Region[] regions = new Region[used.length()];
        // Keep the original UV space but copy only the requested rows directly into each layer.
        int width = 256;
        int height = 0;
        for (int index = used.nextSetBit(0); index >= 0; index = used.nextSetBit(index + 1)) {
            Equipment3DImage image = textures.snapshot(index);
            int top = height;
            this.images.add(new Plane(top, image, null));
            width = Math.max(width, image.width());
            height = Math.addExact(height, image.height());
            int e = textures.emissiveIndex(index);
            int t = textures.tintIndex(index);
            int masks = 0;
            if (e >= 0 || t >= 0) {
                Frame emission = e < 0 ? null : maskFrame(textures.snapshot(e), image);
                Frame tint = t < 0 ? null : (t == e ? emission : maskFrame(textures.snapshot(t), image));
                this.images.add(new Plane(height, image, new Mask(emission, tint)));
                // Keep both original offsets for carrier grouping, UV quantization and glint.
                masks = e < 0 ? 0 : image.height() << 16;
                height = Math.addExact(height, image.height());
                if (t >= 0) {
                    boolean separate = e >= 0 && e != t;
                    masks |= separate ? image.height() * 2 : image.height();
                    if (separate) {
                        height = Math.addExact(height, image.height());
                    }
                }
            }
            Equipment3DTextures.Animation animation = textures.animation(index);
            regions[index] = new Region(top, image.width(), image.height(), masks, animation == null ? null : new Equipment3DAnimationTable.Sequence(animation));
        }
        if (width > 65535 || height > 65535) {
            throw new IllegalArgumentException("The equipment texture atlas exceeds 65535 pixels in width or height");
        }
        this.width = width;
        this.height = height;
        for (Face face : faces) {
            if (face.part() < 0 || face.texture() >= regions.length) {
                continue;
            }
            Region region = regions[face.texture()];
            if (region != null && hasArea(face.pos())) {
                int part = face.waist() ? -1 : face.part();
                this.parts.computeIfAbsent(part, ignored -> new ArrayList<>()).add(new Quad(face, region));
            }
        }
    }

    List<Quad> faces(int part, boolean waistBody) {
        return this.parts.getOrDefault(part == 0 && waistBody ? -1 : part, List.of());
    }

    void copyRows(Equipment3DImage target, int from, int to, @Nullable int[] bounds) {
        int stride = target.width();
        int[] pixels = target.pixels();
        for (Plane plane : this.images) {
            int top = plane.top();
            if (top >= to) {
                break;
            }
            Equipment3DImage image = plane.image();
            int bottom = top + image.height();
            int width = Math.min(stride, image.width());
            for (int row = Math.max(top, from); row < Math.min(bottom, to); row++) {
                int address = (row - from) * 2;
                int left = bounds == null ? 0 : bounds[address];
                int right = bounds == null ? width : Math.min(width, bounds[address + 1]);
                if (right <= left) {
                    continue;
                }
                int offset = (2 + row - from) * stride;
                if (plane.mask() != null) {
                    plane.mask().copyRow(pixels, offset, row - top, left, right);
                } else {
                    System.arraycopy(image.pixels(), (bottom - row - 1) * image.width() + left, pixels, offset + left, right - left);
                }
            }
        }
    }

    private static Frame maskFrame(Equipment3DImage mask, Equipment3DImage base) {
        if (mask.width() != base.width() || mask.height() != base.height()) {
            throw new IllegalArgumentException(TranslationManager.message("resource_pack.equipment3d.texture.mask_size"));
        }
        return new Frame(mask);
    }

    private static boolean hasArea(double[][] corners) {
        double[] second = null;
        boolean valid = false;
        for (double[] corner : corners) {
            for (double value : corner) {
                if (!(value >= -128 && value < 128)) {
                    throw new IllegalArgumentException("Each vertex coordinate must be at least -128 and less than 128 blocks");
                }
            }
            if (corner != corners[0] && !Arrays.equals(corner, corners[0])) {
                if (second == null) {
                    second = corner;
                } else if (!Arrays.equals(corner, second)) {
                    valid = true;
                }
            }
        }
        return valid;
    }

    private record Plane(int top, Equipment3DImage image, @Nullable Mask mask) {
    }

    record Region(int top, int width, int height, int masks, @Nullable Equipment3DAnimationTable.Sequence animation) {
        int maskOffset() {
            return this.masks == 0 ? 0 : this.height;
        }
    }

    record Quad(Face face, Region region) {
        @Nullable
        Region clip() {
            return this.region.animation == null ? null : this.region;
        }
    }
}
