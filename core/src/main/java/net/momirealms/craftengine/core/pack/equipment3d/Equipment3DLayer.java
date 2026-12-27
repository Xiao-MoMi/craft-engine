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

    private static boolean allows(Piece piece, int part) {
        for (int allowed : piece.allowed()) {
            if (allowed == part) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    Equipment3DImage next(Equipment3DAtlas atlas) {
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
        // Slots 0..3 are the sides and 4..5 are the caps.
        int first = this.faces.size();
        int slots = masks != 0 ? HAS_MASK : 0;
        int sides = Math.min(this.reduced ? 4 : 2, carrier.maxFaces());
        if (this.neighbour) {
            sides = this.reduced && this.active == 0 && !carrier.flipXY() && this.piece.hasUniqueSides(box) ? this.uniqueSideCount(box, queue, cursor, sides) : 1;
        }
        boolean caps = !this.neighbour && carrier.maxFaces() != 2 && carrier.height() > 0 && carrier.spans()[0] > 0 && carrier.spans()[1] > 0;
        int capacity = sides + (caps ? 2 : 0);
        int lighting = (sides == 2 ? 0x40 : 0) | (carrier.flipXY() ? 0x80 : 0);
        for (int slot = 0; slot < capacity && cursor < queue.size(); slot++) {
            Quad quad = queue.get(cursor);
            if (quad.region().masks() != masks) {
                break;
            }
            int bit = 1 << (slot < sides ? slot : slot - sides + 4);
            slots |= bit;
            if (quad.face().outline()) {
                lighting |= bit;
            }
            if (quad.clip() != null) {
                slots |= HAS_ANIMATION;
                this.animated = true;
            }
            this.faces.add(quad);
            cursor++;
        }
        this.cursors[box] = cursor;
        int part = carrier.part() | this.active << 4;
        this.controls[box] = first << 16 | slots << 8 | lighting | part << 24;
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
        // Keep the same vertical crop for texture sampling and glint as the individual layers.
        limit = Math.min(limit, queue.size() - cursor);
        double min = 0;
        double max = 0;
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
            if (slot != 0 && (low != min || high != max)) {
                return slot;
            }
            min = low;
            max = high;
        }
        return limit;
    }

    private Equipment3DImage encode(Equipment3DAtlas atlas) {
        int count = this.faces.size();
        int minimum = Math.max(HEADER + this.controls.length + count, this.active * CALIBRATION);
        double min = 1;
        int lastRow = 0;
        boolean sparse = !this.masked && !this.animated;
        for (Quad quad : this.faces) {
            Region region = quad.region();
            minimum = Math.max(minimum, region.width());
            double bottom = 0;
            for (double[] uv : quad.face().uv()) {
                double v = (uv[1] * region.height() + region.top()) / atlas.height;
                min = Math.min(min, v);
                bottom = Math.max(bottom, v);
                if (uv[0] > 1) {
                    minimum = atlas.width;
                }
                if (!(uv[0] >= 0 && uv[0] <= 1 && uv[1] >= 0 && uv[1] <= 1)) {
                    sparse = false;
                }
            }
            if (region.animation() == null) {
                lastRow = Math.max(lastRow, (int) (bottom * atlas.height) + region.maskOffset() + 2);
            }
        }
        // UV quantization and glint use the original dimensions. Animated faces fetch their frames directly.
        boolean crop = !this.masked && !this.animated;
        int from = crop ? Math.max(0, (int) (min * atlas.height) - 1) : 0;
        int to = Math.min(atlas.height, lastRow);
        int height = to - from;
        int logicalHeight = crop ? height : atlas.height;
        boolean uniqueSides = this.neighbour && this.active == 1 && count > 1;
        if (uniqueSides && lastRow >= atlas.height + 2 && height < 65535) {
            // Keep UV jitter at the bottom edge from sampling another face's packed vertices.
            height++;
        }
        int length = count * 12;
        int calibrationLength = this.active * CALIBRATION;
        int originalRows = Math.ceilDiv(length, atlas.width);
        // Preserve the height of static layers to avoid changing interpolation at texel boundaries.
        // The last partial vertex row can share the free space before the calibration records.
        if (crop) {
            minimum = Math.max(minimum, Math.ceilDiv(length + calibrationLength, originalRows + 1));
        }
        int width = Math.clamp((long) Integer.highestOneBit(minimum - 1) << 1, 32, atlas.width);
        int positions = 2 + height;
        int end = positions + (crop ? originalRows : Math.ceilDiv(length, width));
        int glintHeight = 2 + logicalHeight + originalRows;
        Equipment3DImage image = this.animated
                ? new Equipment3DAnimationTable().allocate(width, end, this.faces, glintHeight, atlas.width)
                : new Equipment3DImage(width, end, new int[Math.multiplyExact(width, end)]);
        width = image.width();
        int[] pixels = image.pixels();
        if (!this.animated) {
            pixels[GLINT_HEIGHT] = glintHeight;
        }
        // Row zero holds the header, one control per carrier and one normal per face.
        // Calibration records grow backwards from the end of row one.
        int shift = width <= 256 ? Integer.numberOfTrailingZeros(width) - 4 : 0;
        int layer = Equipment3DProfile.layerId(this.piece.layer()) | shift << 5;
        pixels[0] = MARKER;
        int carriers = this.boxes.size() | (uniqueSides ? UNIQUE_SIDES : 0);
        pixels[1] = layer << 16 | carriers << 8 | this.piece.carrierUv()[0] | this.piece.carrierUv()[1] << 24;
        pixels[2] = pair(logicalHeight, height);
        if (atlas.width > Math.max(256, width)) {
            // Pointers use RGB. Store the original UV width in their two spare alpha bytes.
            pixels[1] |= LOGICAL_WIDTH << 8;
            pixels[ANIMATION_POINTER] |= (atlas.width >>> 8) << 24;
            pixels[GLINT_HEIGHT] |= atlas.width << 24;
        }
        System.arraycopy(this.controls, 0, pixels, HEADER, this.controls.length);
        System.arraycopy(this.calibration, this.calibration.length - calibrationLength, pixels, 2 * width - calibrationLength, calibrationLength);
        if (sparse) {
            if (this.rowBounds == null || this.rowBounds.length < height * 2) {
                this.rowBounds = new int[height * 2];
            } else {
                Arrays.fill(this.rowBounds, 0, height * 2, 0);
            }
        }
        int[] bounds = sparse ? this.rowBounds : null;
        this.writeGeometry(
                atlas,
                image,
                positions * width,
                from,
                logicalHeight,
                bounds
        );
        atlas.copyRows(image, from, to, bounds);
        return image;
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
                // Keep a texel on both sides of the quantized UVs for filtering and vertex jitter.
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
        int x = coordinate(position[0]);
        int y = coordinate(position[1]);
        int z = coordinate(position[2]);
        pixels[offset] = Integer.rotateRight(x << 12 | y >>> 8, 8);
        pixels[offset + 1] = Integer.rotateRight(y << 24 | z << 4, 8);
    }

    private static int normal(double[] a, double[] b, double[] c) {
        // Octahedral normals must use the same quantized coordinates the shader decodes.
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
