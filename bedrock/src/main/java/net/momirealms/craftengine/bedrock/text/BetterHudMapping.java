package net.momirealms.craftengine.bedrock.text;

import it.unimi.dsi.fastutil.ints.*;

import java.io.*;
import java.util.*;

public record BetterHudMapping(List<Group> groups, Map<String, Map<Integer, Glyph>> fonts, String spaceFont, String defaultFont, Map<Integer, Integer> tintOffsets) {
    public static final int MAX_GROUPS = 256;
    public static final int MAX_GLYPHS = 1_000_000;
    public static final int MAX_FONTS = 8192;
    public static final int GROUP_BYTES = 8;
    public static final int MAX_TINTS = 32;
    private static final int VERSION = 2;

    public BetterHudMapping {
        if (groups.isEmpty() || groups.size() > MAX_GROUPS || fonts.size() > MAX_FONTS || spaceFont.isEmpty() || tintOffsets.size() > MAX_TINTS) {
            throw new IllegalArgumentException("Invalid BetterHud mapping");
        }
        groups = List.copyOf(groups);
        int remaining = MAX_GLYPHS;
        Map<String, Map<Integer, Glyph>> copy = new HashMap<>();
        for (Map.Entry<String, Map<Integer, Glyph>> entry : fonts.entrySet()) {
            Map<Integer, Glyph> font = entry.getValue();
            remaining -= font.size();
            if (remaining < 0) {
                throw new IllegalArgumentException("Too many BetterHud glyphs");
            }
            for (Glyph glyph : font.values()) {
                if (glyph.group < -1 || glyph.group >= groups.size() || glyph.texture < -1 || glyph.texture > 9999
                        || (glyph.group >= 0 && (groups.get(glyph.group).kind == Kind.IMAGE) != (glyph.texture >= 0))) {
                    throw new IllegalArgumentException("Invalid BetterHud glyph");
                }
            }
            copy.put(entry.getKey(), Int2ObjectMaps.unmodifiable(new Int2ObjectOpenHashMap<>(font)));
        }
        fonts = Map.copyOf(copy);
        tintOffsets = Int2IntMaps.unmodifiable(new Int2IntOpenHashMap(tintOffsets));
    }

    public Int2ObjectMap<Glyph> font(String name) {
        return (Int2ObjectMap<Glyph>) this.fonts.get(name);
    }

    public int texture(int texture, int color) {
        if (color == 0xffffff || this.tintOffsets.isEmpty()) {
            return texture;
        }
        return texture + ((Int2IntMap) this.tintOffsets).get(color);
    }

    public byte[] encode() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(this.groups.stream().anyMatch(group -> group.kind == Kind.HEAD) ? VERSION : 1);
            out.writeUTF(this.spaceFont);
            out.writeUTF(this.defaultFont);
            out.writeInt(this.tintOffsets.size());
            for (Map.Entry<Integer, Integer> entry : new TreeMap<>(this.tintOffsets).entrySet()) {
                out.writeInt(entry.getKey());
                out.writeInt(entry.getValue());
            }
            out.writeInt(this.groups.size());
            for (Group group : this.groups) {
                out.writeDouble(group.guiX);
                out.writeDouble(group.guiY);
                out.writeInt(group.layer);
                out.writeByte(group.kind.id);
                out.writeDouble(group.scale);
                out.writeDouble(group.scaleX);
                out.writeInt(group.pivotX);
                out.writeDouble(group.opacity);
            }
            out.writeInt(this.fonts.size());
            // 相同映射必须产生完全一致的指纹，与 HashMap 迭代顺序无关。
            for (Map.Entry<String, Map<Integer, Glyph>> entry : new TreeMap<>(this.fonts).entrySet()) {
                out.writeUTF(entry.getKey());
                Map<Integer, Glyph> font = entry.getValue();
                int[] codes = font.keySet().stream().mapToInt(Integer::intValue).toArray();
                Arrays.sort(codes);
                out.writeInt(codes.length);
                for (int code : codes) {
                    Glyph glyph = font.get(code);
                    out.writeInt(code);
                    out.writeInt(glyph.group);
                    out.writeInt(glyph.advance);
                    out.writeInt(glyph.x);
                    out.writeInt(glyph.y);
                    out.writeInt(glyph.width);
                    out.writeInt(glyph.height);
                    out.writeInt(glyph.texture);
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot encode BetterHud mapping", e);
        }
        return bytes.toByteArray();
    }

    public static BetterHudMapping decode(byte[] bytes) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int version = in.readInt();
            if (version != 1 && version != VERSION) {
                throw new IllegalArgumentException("Unsupported BetterHud mapping version");
            }
            String spaceFont = in.readUTF();
            String defaultFont = in.readUTF();
            Map<Integer, Integer> tints = new HashMap<>();
            for (int i = count(in, MAX_TINTS); i > 0; i--) {
                int color = in.readInt();
                int offset = count(in, 9999);
                if (color < 0 || color > 0xffffff || tints.put(color, offset) != null) {
                    throw new IllegalArgumentException("Invalid BetterHud tint");
                }
            }
            List<Group> groups = new ArrayList<>();
            for (int i = count(in, MAX_GROUPS); i > 0; i--) {
                groups.add(new Group(
                        in.readDouble(),
                        in.readDouble(),
                        in.readInt(),
                        Kind.read(in.readUnsignedByte(), version),
                        in.readDouble(),
                        in.readDouble(),
                        in.readInt(),
                        in.readDouble()
                ));
            }
            int remaining = MAX_GLYPHS;
            Map<String, Map<Integer, Glyph>> fonts = new HashMap<>();
            for (int i = count(in, MAX_FONTS); i > 0; i--) {
                String name = in.readUTF();
                Int2ObjectOpenHashMap<Glyph> glyphs = new Int2ObjectOpenHashMap<>();
                int size = count(in, remaining);
                remaining -= size;
                for (int j = 0; j < size; j++) {
                    int code = in.readInt();
                    Glyph glyph = new Glyph(
                            in.readInt(),
                            in.readInt(),
                            in.readInt(),
                            in.readInt(),
                            in.readInt(),
                            in.readInt(),
                            in.readInt()
                    );
                    if (!Character.isValidCodePoint(code) || glyphs.put(code, glyph) != null) {
                        throw new IllegalArgumentException("Invalid BetterHud code point");
                    }
                }
                if (fonts.put(name, glyphs) != null) {
                    throw new IllegalArgumentException("Duplicate BetterHud font");
                }
            }
            if (in.available() != 0) {
                throw new IllegalArgumentException("Trailing BetterHud mapping data");
            }
            return new BetterHudMapping(groups, fonts, spaceFont, defaultFont, tints);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid BetterHud mapping", e);
        }
    }

    private static int count(DataInputStream in, int max) throws IOException {
        int value = in.readInt();
        if (value < 0 || value > max) {
            throw new IllegalArgumentException("Invalid BetterHud mapping count");
        }
        return value;
    }

    public enum Kind {
        TEXT(0), IMAGE(1), HEAD(2);

        private final byte id;

        Kind(int id) {
            this.id = (byte) id;
        }

        public byte id() {
            return this.id;
        }

        private static Kind read(int id, int version) {
            if (id == HEAD.id && version >= 2) {
                return HEAD;
            }
            return switch (id) {
                case 0 -> TEXT;
                case 1 -> IMAGE;
                default -> throw new IllegalArgumentException("Invalid BetterHud group type");
            };
        }
    }

    public record Group(
            double guiX,
            double guiY,
            int layer,
            Kind kind,
            double scale,
            double scaleX,
            int pivotX,
            double opacity
    ) {
        public Group {
            if (!Double.isFinite(guiX) || !Double.isFinite(guiY) || !Double.isFinite(scale) || !Double.isFinite(scaleX)
                    || !Double.isFinite(opacity) || scale <= 0 || scaleX <= 0 || opacity < 0 || opacity > 1) {
                throw new IllegalArgumentException("Invalid BetterHud group");
            }
        }
    }

    public record Glyph(
            int group,
            int advance,
            int x,
            int y,
            int width,
            int height,
            int texture
    ) {
    }
}
