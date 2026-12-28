package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAnimation.Frame;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModel.Face;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DTextures.Mask;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class Equipment3DAtlas {
    final int width;
    final int height;
    private final List<Plane> images = new ArrayList<>();
    private final Map<Integer, List<Quad>> parts = new HashMap<>();

    Equipment3DAtlas(Equipment3DTextures textures, List<Face> faces) {
        BitSet used = textures.prepare(faces);
        Region[] regions = new Region[used.length()];
        // 先按原始 UV 布局记录各贴图的位置，生成每层时再按需复制行，避免分配整张图集
        int width = 256;
        int height = 0;
        for (int index = used.nextSetBit(0); index >= 0; index = used.nextSetBit(index + 1)) {
            Equipment3DImage image = textures.snapshot(index);
            int top = height;
            this.images.add(new Plane(top, image, null));
            width = Math.max(width, image.width());
            height = Math.addExact(height, image.height());
            int emissiveIndex = textures.emissiveIndex(index);
            int tintIndex = textures.tintIndex(index);
            int maskOffsets = 0;
            if (emissiveIndex >= 0 || tintIndex >= 0) {
                Frame emission = emissiveIndex < 0 ? null : maskFrame(textures.snapshot(emissiveIndex), image);
                Frame tint = tintIndex < 0 ? null : (tintIndex == emissiveIndex ? emission : maskFrame(textures.snapshot(tintIndex), image));
                this.images.add(new Plane(height, image, new Mask(emission, tint)));
                // 两张遮罩合并存储，但载体分组、UV 量化和附魔光效仍依赖原布局
                // 高 16 位存自发光遮罩的行偏移，低 16 位存染色遮罩的行偏移
                maskOffsets = emissiveIndex < 0 ? 0 : image.height() << 16;
                height = Math.addExact(height, image.height());
                if (tintIndex >= 0) {
                    boolean separate = emissiveIndex >= 0 && emissiveIndex != tintIndex;
                    maskOffsets |= separate ? image.height() * 2 : image.height();
                    if (separate) {
                        height = Math.addExact(height, image.height());
                    }
                }
            }
            Equipment3DTextures.Animation animation = textures.animation(index);
            regions[index] = new Region(top, image.width(), image.height(), maskOffsets, animation == null ? null : new Equipment3DAnimationTable.Sequence(animation));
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
                // 腰部和躯干共用部位编号 0，单独存放腰部的面以便导出护腿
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
                int boundsIndex = (row - from) * 2;
                int left = bounds == null ? 0 : bounds[boundsIndex];
                int right = bounds == null ? width : Math.min(width, bounds[boundsIndex + 1]);
                if (right <= left) {
                    continue;
                }
                // 跳过两行元数据，原图按 UV 方向倒序复制，遮罩已在构造时翻转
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

    static boolean hasArea(double[][] corners) {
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
