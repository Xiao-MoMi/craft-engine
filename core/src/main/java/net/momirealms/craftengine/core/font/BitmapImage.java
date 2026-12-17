package net.momirealms.craftengine.core.font;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.FormatUtils;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class BitmapImage implements Supplier<JsonObject>, Image {
    private final Key id;
    private final Key font;
    private final int height;
    private final int ascent;
    private final String file;
    private final int[][] codepointGrid;
    private BedrockImageRenderMode renderMode = BedrockImageRenderMode.GLYPH;
    private Int2ObjectMap<BedrockImageRenderMode> cellModes = Int2ObjectMaps.emptyMap();

    public BitmapImage(Key id, Key font, int height, int ascent, String file, int[][] codepointGrid) {
        this.id = id;
        this.font = font;
        this.height = height;
        this.ascent = ascent;
        this.file = file;
        this.codepointGrid = codepointGrid;
    }

    static void resolveRenderModes(Map<Key, Image> images, Map<Key, BedrockImageRenderMode> modes) {
        Map<BitmapImage, Int2ObjectMap<BedrockImageRenderMode>> overrides = new HashMap<>();
        for (Map.Entry<Key, Image> entry : images.entrySet()) {
            Image image = entry.getValue();
            if (image instanceof BitmapImage bitmap) {
                bitmap.renderMode = modes.getOrDefault(entry.getKey(), BedrockImageRenderMode.GLYPH);
                continue;
            }
            // 在本轮图片全部注册后绑定引用，避免旧引用在重载后才解析到新图片
            if (!(image instanceof ReferenceImage ref) || !(ref.image() instanceof BitmapImage bitmap)) {
                continue;
            }
            BedrockImageRenderMode mode = modes.get(entry.getKey());
            if (mode == null || !bitmap.isValidCoordinate(ref.row(), ref.col())) {
                continue;
            }
            int codepoint = bitmap.codepointAt(ref.row(), ref.col());
            if (codepoint == 0) {
                continue;
            }
            // 只有显式配置才参与合并，默认 GLYPH 不能将 IMAGE 升级为 BOTH
            BedrockImageRenderMode base = modes.get(bitmap.id());
            BedrockImageRenderMode effective = base == null ? mode : base.merge(mode);
            overrides.computeIfAbsent(bitmap, key -> new Int2ObjectOpenHashMap<>(1)).merge(codepoint, effective, BedrockImageRenderMode::merge);
        }
        overrides.forEach((bitmap, cells) -> bitmap.cellModes = cells);
    }

    @Override
    public String miniMessageAt(int row, int col) {
        int codepoint = this.codepointGrid[row][col];
        return FormatUtils.miniMessageFont(new String(Character.toChars(codepoint)), this.font.toString());
    }

    @Override
    public String mineDownAt(int row, int col) {
        int codepoint = this.codepointGrid[row][col];
        return FormatUtils.mineDownFont(new String(Character.toChars(codepoint)), this.font.toString());
    }

    public int height() {
        return height;
    }

    public int ascent() {
        return ascent;
    }

    public String file() {
        return file;
    }

    public Key font() {
        return font;
    }

    @Override
    public Key id() {
        return id;
    }

    public int[][] codepointGrid() {
        return this.codepointGrid.clone();
    }

    public int rows() {
        return this.codepointGrid.length;
    }

    public int columns() {
        return this.codepointGrid[0].length;
    }

    @Override
    @Nullable
    public ImageGlyph glyphAt(int row, int column) {
        if (!this.isValidCoordinate(row, column)) {
            return null;
        }
        int codepoint = this.codepointGrid[row][column];
        if (codepoint == 0) {
            return null;
        }
        BedrockImageRenderMode mode = this.cellModes.getOrDefault(codepoint, this.renderMode);
        return new ImageGlyph(this.font.asString(), codepoint, this.height, this.ascent, mode);
    }

    @Override
    public int codepointAt(int row, int column) {
        if (!isValidCoordinate(row, column)) {
            throw new IndexOutOfBoundsException("Invalid index: (" + row + ", " + column + ") for image " + id());
        }
        return this.codepointGrid[row][column];
    }

    @SuppressWarnings("all")
    @Override
    public Component componentAt(int row, int column) {
        int codepoint = codepointAt(row, column);
        return Component.text(new String(Character.toChars(codepoint))).font(net.kyori.adventure.key.Key.key(font().toString()));
    }

    public boolean isValidCoordinate(int row, int column) {
        return row >= 0 && row < this.codepointGrid.length && column >= 0 && column < this.codepointGrid[row].length;
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (object == null || getClass() != object.getClass()) return false;
        BitmapImage image = (BitmapImage) object;
        return this.id.equals(image.id);
    }

    @Override
    public int hashCode() {
        return this.id.hashCode();
    }

    @Override
    public JsonObject get() {
        JsonObject jsonObject = new JsonObject();
        jsonObject.addProperty("type", "bitmap");
        jsonObject.addProperty("height", this.height);
        jsonObject.addProperty("ascent", this.ascent);
        jsonObject.addProperty("file", this.file);
        JsonArray charArray = new JsonArray();
        jsonObject.add("chars", charArray);
        for (int[] codepoints : this.codepointGrid) {
            StringBuilder stringBuilder = new StringBuilder();
            for (int codepoint : codepoints) {
                stringBuilder.append(CharacterUtils.encodeCharsToUnicode(Character.toChars(codepoint)));
            }
            // to deceive Gson
            charArray.add(stringBuilder.toString());
        }
        return jsonObject;
    }
}
