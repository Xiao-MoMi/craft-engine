package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAtlas.Quad;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DAtlas.Region;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DProfile.Carrier;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DProfile.Piece;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class Equipment3DLayer {
    static final int MARKER = 0xfa0b2d0e;
    static final int ANIMATION_POINTER = 3;
    static final int GLINT_HEIGHT = 4;
    static final int HEADER = 5;
    private static final int CALIBRATION = 5;
    static final int HAS_MASK = 0x40;
    static final int HAS_ANIMATION = 0x80;
    private static final int LOGICAL_WIDTH = 0x40;
    private static final int UNIQUE_SIDES = 0x80;
    private final Piece piece;
    private final List<Quad> faces = new ArrayList<>();
    private final int[] controls;
    private final int[] calibration;
    private final int[] cursors;
    private final List<List<Quad>> boxes;
    private final boolean reduced;
    private final boolean neighbour;
    private int[] vertices;
    private int[] rowBounds;
    private int active;
    private boolean animated;
    private boolean masked;

    Equipment3DLayer(Piece piece, Equipment3DAtlas atlas, boolean reduced) {
        this.piece = piece;
        this.reduced = reduced;
        this.neighbour = Equipment3DProfile.neighbourLookup(piece.layer());
        int count = piece.carrier().size();
        this.controls = new int[count];
        this.calibration = new int[CALIBRATION * count];
        this.cursors = new int[count];
        this.boxes = new ArrayList<>(count);
        for (Carrier carrier : piece.carrier()) {
            this.boxes.add(carrier != null && allows(piece, carrier.part()) ? atlas.faces(carrier.part(), piece.waistBody()) : List.of());
        }
    }

    static boolean allows(Piece piece, int part) {
        for (int allowed : piece.allowed()) {
            if (allowed == part) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    Equipment3DImage next(Equipment3DAtlas atlas) {
        // 每个原版立方体能承载的面数有限，保留各自的游标，让下一层从未编码的面继续
        this.faces.clear();
        this.active = 0;
        this.animated = false;
        this.masked = false;
        for (int box = 0; box < this.boxes.size(); box++) {
            this.packCarrier(box, this.piece.carrier().get(box));
        }
        if (this.faces.isEmpty()) {
            return null;
        }
        if (this.faces.size() > 255 || this.active > 16) {
            throw new IllegalArgumentException("The equipment layer contains more data than its texture can hold");
        }
        return this.encode(atlas);
    }

    private void packCarrier(int box, @Nullable Carrier carrier) {
        List<Quad> queue = this.boxes.get(box);
        int cursor = this.cursors[box];
        if (carrier == null || cursor == queue.size()) {
            this.controls[box] = 0;
            return;
        }

        int masks = queue.get(cursor).region().masks();
        this.masked |= masks != 0;
        // 侧面占第 0～3 位，顶面和底面固定占第 4、5 位，即使只用了两个侧面也要保留这套编号
        int firstFace = this.faces.size();
        int slotFlags = masks != 0 ? HAS_MASK : 0;
        int sides = Math.min(this.reduced ? 4 : 2, carrier.maxFaces());
        if (this.neighbour) {
            boolean canMergeSides = this.reduced && this.active == 0 && !carrier.flipXY() && this.piece.hasUniqueSides(box);
            sides = canMergeSides ? this.uniqueSideCount(box, queue, cursor, sides) : 1;
        }
        boolean caps = !this.neighbour && carrier.maxFaces() != 2 && carrier.height() > 0 && carrier.spans()[0] > 0 && carrier.spans()[1] > 0;
        int capacity = sides + (caps ? 2 : 0);
        int lightingFlags = (sides == 2 ? 0x40 : 0) | (carrier.flipXY() ? 0x80 : 0);
        for (int slot = 0; slot < capacity && cursor < queue.size(); slot++) {
            Quad quad = queue.get(cursor);
            // 同一载体共用一组遮罩偏移，偏移不同的面留到下一层
            if (quad.region().masks() != masks) {
                break;
            }
            int bit = 1 << (slot < sides ? slot : slot - sides + 4);
            slotFlags |= bit;
            if (quad.face().outline()) {
                lightingFlags |= bit;
            }
            if (quad.clip() != null) {
                slotFlags |= HAS_ANIMATION;
                this.animated = true;
            }
            this.faces.add(quad);
            cursor++;
        }
        this.cursors[box] = cursor;
        // A 通道的高 4 位索引本层的校准记录，低 4 位标识模型部位
        int partAndCalibration = carrier.part() | this.active << 4;
        this.controls[box] = firstFace << 16 | slotFlags << 8 | lightingFlags | partAndCalibration << 24;
        this.active++;
        int base = this.calibration.length - this.active * CALIBRATION;
        this.calibration[base] = pair(signed(carrier.offset()[0]), signed(carrier.offset()[1]));
        this.calibration[base + 1] = pair(signed(carrier.offset()[2]), span(carrier.height()));
        this.calibration[base + 2] = pair(signed(carrier.anchors()[1]), signed(carrier.anchors()[2]));
        this.calibration[base + 3] = pair(span(carrier.spans()[0]), span(carrier.spans()[1]));
        this.calibration[base + 4] = Integer.rotateRight(masks, 8);
    }

    private int uniqueSideCount(int box, List<Quad> queue, int cursor, int limit) {
        Quad first = queue.get(cursor);
        if (first.clip() != null || cursor + 1 == queue.size()) {
            return 1;
        }
        for (int i = box + 1; i < this.boxes.size(); i++) {
            if (this.cursors[i] < this.boxes.get(i).size()) {
                return 1;
            }
        }
        // 只合并纵向 UV 范围相同的面，保证贴图和附魔光效的采样范围与分层绘制时一致
        limit = Math.min(limit, queue.size() - cursor);
        double minV = 0;
        double maxV = 0;
        for (int slot = 0; slot < limit; slot++) {
            Quad quad = queue.get(cursor + slot);
            if (quad.region() != first.region()) {
                return slot;
            }
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (double[] uv : quad.face().uv()) {
                low = Math.min(low, uv[1]);
                high = Math.max(high, uv[1]);
            }
            if (slot != 0 && (low != minV || high != maxV)) {
                return slot;
            }
            minV = low;
            maxV = high;
        }
        return limit;
    }

    private Equipment3DImage encode(Equipment3DAtlas atlas) {
        int faceCount = this.faces.size();
        int minimumWidth = Math.max(HEADER + this.controls.length + faceCount, this.active * CALIBRATION);
        double minV = 1;
        int lastRowExclusive = 0;
        // 动画和遮罩依赖原图集的 UV 坐标，只有不带遮罩的静态层可以从顶部裁剪
        boolean crop = !this.masked && !this.animated;
        boolean sparse = crop;
        for (Quad quad : this.faces) {
            Region region = quad.region();
            minimumWidth = Math.max(minimumWidth, region.width());
            double maxV = 0;
            for (double[] uv : quad.face().uv()) {
                double v = (uv[1] * region.height() + region.top()) / atlas.height;
                minV = Math.min(minV, v);
                maxV = Math.max(maxV, v);
                if (uv[0] > 1) {
                    minimumWidth = atlas.width;
                }
                if (!(uv[0] >= 0 && uv[0] <= 1 && uv[1] >= 0 && uv[1] <= 1)) {
                    sparse = false;
                }
            }
            if (region.animation() == null) {
                lastRowExclusive = Math.max(lastRowExclusive, (int) (maxV * atlas.height) + region.maskOffset() + 2);
            }
        }
        // 带动画的面直接从帧表取样，实际复制的行数可以小于 UV 量化和附魔光效使用的逻辑高度
        int from = crop ? Math.max(0, (int) (minV * atlas.height) - 1) : 0;
        int to = Math.min(atlas.height, lastRowExclusive);
        int textureRows = to - from;
        int logicalHeight = crop ? textureRows : atlas.height;
        boolean uniqueSides = this.neighbour && this.active == 1 && faceCount > 1;
        if (uniqueSides && lastRowExclusive >= atlas.height + 2 && textureRows < 65535) {
            // 底部留一行空白，避免 UV 抖动时采到紧随贴图的顶点数据
            textureRows++;
        }
        // 每个面有 4 个顶点，每个顶点用 2 个像素存坐标、1 个像素存 UV
        int vertexTexels = faceCount * 12;
        int calibrationLength = this.active * CALIBRATION;
        int originalVertexRows = Math.ceilDiv(vertexTexels, atlas.width);
        // 静态层缩窄时保持总高度不变，避免改变像素边界的插值结果
        // 顶点数据超出的部分可放到校准记录前的空位
        if (crop) {
            minimumWidth = Math.max(minimumWidth, Math.ceilDiv(vertexTexels + calibrationLength, originalVertexRows + 1));
        }
        int width = Math.clamp((long) Integer.highestOneBit(minimumWidth - 1) << 1, 32, atlas.width);
        int vertexStartRow = 2 + textureRows;
        int geometryHeight = vertexStartRow + (crop ? originalVertexRows : Math.ceilDiv(vertexTexels, width));
        int glintHeight = 2 + logicalHeight + originalVertexRows;
        Equipment3DImage image = this.animated
                ? new Equipment3DAnimationTable().allocate(width, geometryHeight, this.faces, glintHeight, atlas.width)
                : new Equipment3DImage(width, geometryHeight, new int[Math.multiplyExact(width, geometryHeight)]);
        if (!this.animated) {
            image.pixels()[GLINT_HEIGHT] = glintHeight;
        }
        this.writeMetadata(image, atlas.width, logicalHeight, textureRows, uniqueSides);
        if (sparse) {
            if (this.rowBounds == null || this.rowBounds.length < textureRows * 2) {
                this.rowBounds = new int[textureRows * 2];
            } else {
                Arrays.fill(this.rowBounds, 0, textureRows * 2, 0);
            }
        }
        int[] bounds = sparse ? this.rowBounds : null;
        this.writeGeometry(
                atlas,
                image,
                vertexStartRow * image.width(),
                from,
                logicalHeight,
                bounds
        );
        atlas.copyRows(image, from, to, bounds);
        return image;
    }

    private void writeMetadata(Equipment3DImage image, int atlasWidth, int logicalHeight, int textureRows, boolean uniqueSides) {
        // 首行依次存放图层参数、各载体的控制信息和各面的法线，第二行从右往左写入校准记录
        int width = image.width();
        int[] pixels = image.pixels();
        int shift = width <= 256 ? Integer.numberOfTrailingZeros(width) - 4 : 0;
        int layer = Equipment3DProfile.layerId(this.piece.layer()) | shift << 5;
        pixels[0] = MARKER;
        int carriers = this.boxes.size() | (uniqueSides ? UNIQUE_SIDES : 0);
        pixels[1] = layer << 16 | carriers << 8 | this.piece.carrierUv()[0] | this.piece.carrierUv()[1] << 24;
        pixels[2] = pair(logicalHeight, textureRows);
        if (atlasWidth > Math.max(256, width)) {
            // 动画表地址和附魔光效高度只占 RGB，两个空闲的 A 通道分别存原图集宽度的高、低字节
            pixels[1] |= LOGICAL_WIDTH << 8;
            pixels[ANIMATION_POINTER] |= (atlasWidth >>> 8) << 24;
            pixels[GLINT_HEIGHT] |= atlasWidth << 24;
        }
        int calibrationLength = this.active * CALIBRATION;
        System.arraycopy(this.controls, 0, pixels, HEADER, this.controls.length);
        System.arraycopy(this.calibration, this.calibration.length - calibrationLength, pixels, 2 * width - calibrationLength, calibrationLength);
    }

    private void writeGeometry(
            Equipment3DAtlas atlas,
            Equipment3DImage image,
            int start,
            int from,
            int logicalHeight,
            @Nullable int[] bounds
    ) {
        int[] pixels = image.pixels();
        int length = this.faces.size() * 12;
        boolean wrap = start + length > pixels.length;
        if (wrap && (this.vertices == null || this.vertices.length < length)) {
            this.vertices = new int[length];
        }
        int[] target = wrap ? this.vertices : pixels;
        int cursor = wrap ? 0 : start;
        int normalIndex = HEADER + this.controls.length;
        for (Quad quad : this.faces) {
            double[][] corners = quad.face().pos();
            pixels[normalIndex++] = normal(corners[0], corners[1], corners[3]);
            Region region = quad.region();
            int minU = 65535;
            int minV = 65535;
            int maxU = 0;
            int maxV = 0;
            for (int i = 0; i < 4; i++) {
                writePosition(target, cursor, corners[i]);
                double[] uv = quad.face().uv()[i];
                double u = uv[0] * region.width() / atlas.width;
                double v = (uv[1] * region.height() + region.top()) / atlas.height;
                if (logicalHeight != atlas.height) {
                    v = (v * atlas.height - from) / logicalHeight;
                }
                int x = (int) (Math.clamp(u, 0, 1) * 65535);
                int y = (int) (Math.clamp(v, 0, 1) * 65535);
                target[cursor + 2] = pair(x, y);
                if (bounds != null) {
                    minU = Math.min(minU, x);
                    maxU = Math.max(maxU, x);
                    minV = Math.min(minV, y);
                    maxV = Math.max(maxV, y);
                }
                cursor += 3;
            }
            if (bounds != null) {
                // 量化后的 UV 范围四周各多留一个像素，给纹理过滤和顶点抖动留出采样余量
                int left = Math.max(0, (int) ((long) minU * atlas.width / 65535) - 1);
                int right = Math.min(image.width(), (int) Math.ceilDiv((long) maxU * atlas.width, 65535) + 1);
                int top = Math.max(0, (int) ((long) minV * logicalHeight / 65535) - 1);
                int bottom = Math.min(logicalHeight, (int) Math.ceilDiv((long) maxV * logicalHeight, 65535) + 1);
                for (int i = top * 2; i < bottom * 2; i += 2) {
                    bounds[i] = bounds[i + 1] == 0 ? left : Math.min(bounds[i], left);
                    bounds[i + 1] = Math.max(bounds[i + 1], right);
                }
            }
        }
        if (wrap) {
            int tail = pixels.length - start;
            System.arraycopy(target, 0, pixels, start, tail);
            System.arraycopy(target, tail, pixels, image.width(), length - tail);
        }
    }

    private static int signed(double value) {
        return Math.clamp(Math.round(value * 4096), -32768, 32767) & 65535;
    }

    private static int span(double value) {
        return Math.clamp(Math.round(value * 256), 0, 65535);
    }

    private static int pair(int first, int second) {
        return Integer.rotateRight(first << 16 | second, 8);
    }

    private static int coordinate(double value) {
        return (int) (0x80000 + value * 4096);
    }

    private static void writePosition(int[] pixels, int offset, double[] position) {
        // 每个坐标占 20 位，Y 跨两个像素存放，右旋 8 位将着色器读取的 RGBA 转为 Java 的 ARGB
        int x = coordinate(position[0]);
        int y = coordinate(position[1]);
        int z = coordinate(position[2]);
        pixels[offset] = Integer.rotateRight(x << 12 | y >>> 8, 8);
        pixels[offset + 1] = Integer.rotateRight(y << 24 | z << 4, 8);
    }

    private static int normal(double[] a, double[] b, double[] c) {
        // 八面体编码前先用量化后的坐标计算法线，确保法线与着色器解码出的顶点一致
        double ux = coordinate(a[0]) - coordinate(b[0]);
        double uy = coordinate(a[1]) - coordinate(b[1]);
        double uz = coordinate(a[2]) - coordinate(b[2]);
        double vx = coordinate(a[0]) - coordinate(c[0]);
        double vy = coordinate(a[1]) - coordinate(c[1]);
        double vz = coordinate(a[2]) - coordinate(c[2]);
        double x = uy * vz - uz * vy;
        double y = uz * vx - ux * vz;
        double z = ux * vy - uy * vx;
        double sum = Math.abs(x) + Math.abs(y) + Math.abs(z);
        if (sum == 0) {
            return 0;
        }
        x /= sum;
        y /= sum;
        if (z < 0) {
            double previous = x;
            x = (1 - Math.abs(y)) * (x < 0 ? -1 : 1);
            y = (1 - Math.abs(previous)) * (y < 0 ? -1 : 1);
        }
        int px = (int) Math.round((x * 0.5 + 0.5) * 65535);
        int py = (int) Math.round((y * 0.5 + 0.5) * 65535);
        return pair(px == 0 && py == 0 ? 1 : px, py);
    }
}
