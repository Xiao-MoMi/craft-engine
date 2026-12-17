package net.momirealms.craftengine.core.pack.bedrock.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Group;
import net.momirealms.craftengine.bedrock.text.BetterHudMapping.Kind;
import net.momirealms.craftengine.core.pack.bedrock.font.Glyph;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;
import net.momirealms.craftengine.core.util.ImageUtils;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

public final class BetterHudCompiler {
    private static final int SPACE_CENTER = 0xD0000;
    private static final int GLOBAL_SPACES = 2 * 8192 + 1;
    private static final int IMAGE_START = 0xC0000;
    private final PluginLogger logger;
    private final BooleanSupplier cancelled;
    private final Map<Integer, BetterHudShader> shaders;
    private final BetterHudBitmaps bitmaps;
    private final Set<String> imageFiles;
    private final List<HeadRow> heads = new ArrayList<>();
    private final Map<Integer, List<String>> headFonts = new HashMap<>();
    private final Map<Group, Integer> groups = new LinkedHashMap<>();
    private final Map<String, Map<Integer, BetterHudMapping.Glyph>> fonts = new HashMap<>();
    private String spaceFont = "";
    private String defaultFont = "";
    private int glyphCount;

    private BetterHudCompiler(Map<String, byte[]> resources, PluginLogger logger, Set<String> imageFiles, int staticGuiScale, BooleanSupplier cancelled) {
        this.logger = logger;
        this.cancelled = cancelled;
        this.checkCancelled();
        this.shaders = BetterHudShader.read(resources, logger, staticGuiScale);
        this.bitmaps = new BetterHudBitmaps(resources);
        this.imageFiles = imageFiles;
    }

    public static Set<Key> fontIds(String namespace, Stream<String> paths) {
        String prefix = "assets/" + namespace + "/font/";
        Set<Key> fonts = new HashSet<>();
        paths.forEach(path -> {
            if (!path.endsWith(".json")) {
                return;
            }
            // 以本轮实际输出的字体名为准，覆盖包与根目录下的同一字体共用一个 ID。
            int start = path.startsWith(prefix) ? 0 : path.indexOf('/') + 1;
            if (path.startsWith(prefix, start) && path.length() > start + prefix.length() + 5) {
                fonts.add(Key.of(namespace, path.substring(start + prefix.length(), path.length() - 5)));
            }
        });
        return Set.copyOf(fonts);
    }

    @Nullable
    public static BetterHudPack compile(
            String namespace,
            Map<String, byte[]> resources,
            PluginLogger logger,
            Set<Integer> colors,
            Map<String, Set<Integer>> selfHeads,
            Set<String> imageFiles,
            int staticGuiScale,
            BooleanSupplier cancelled
    ) {
        try {
            BetterHudCompiler compiler = new BetterHudCompiler(resources, logger, imageFiles, staticGuiScale, cancelled);
            String prefix = "assets/" + namespace + "/font/";
            // 以实际资源键稳定分配组与纹理编号，避免依赖混淆器的注册顺序。
            List<String> paths = resources.keySet().stream().filter(path -> path.startsWith(prefix) && path.endsWith(".json")).sorted().toList();
            for (String path : paths) {
                compiler.checkCancelled();
                String name = namespace + ":" + path.substring(prefix.length(), path.length() - 5);
                compiler.font(name, resources.get(path));
            }
            compiler.checkCancelled();
            compiler.finishHeads(selfHeads);
            if (compiler.groups.isEmpty() && !compiler.heads.isEmpty() && !compiler.spaceFont.isEmpty()) {
                // 即使所有头像均不可见，也要给 Geyser 保留识别并过滤原始 BetterHud 条的字体键。
                return new BetterHudPack(namespace, new BetterHudPack.Fonts(compiler.defaultFont, compiler.spaceFont), List.of(), List.of());
            }
            if (compiler.spaceFont.isEmpty() || compiler.groups.isEmpty()) {
                throw new IllegalArgumentException("Missing BetterHud global spacing font or visible glyphs in " + namespace);
            }
            List<BufferedImage> textures = compiler.bitmaps.finish();
            Map<Integer, Integer> tints = compiler.tints(colors, textures);
            compiler.checkCancelled();
            BetterHudMapping mapping = new BetterHudMapping(List.copyOf(compiler.groups.keySet()), compiler.fonts, compiler.spaceFont, compiler.defaultFont, tints);
            compiler.checkCancelled();
            BetterHudPack pack = new BetterHudPack(namespace, textures, mapping);
            return cancelled.getAsBoolean() ? null : pack;
        } catch (CancellationException ignored) {
            return null;
        } catch (RuntimeException exception) {
            logger.warn("Cannot compile rendered BetterHud resources. " + exception.getMessage());
            return null;
        }
    }

    private void checkCancelled() {
        if (this.cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
    }

    private Map<Integer, Integer> tints(Set<Integer> colors, List<BufferedImage> textures) {
        if (colors.isEmpty() || textures.isEmpty()) {
            return Map.of();
        }
        int count = textures.size();
        long pixels = textures.stream().mapToLong(image -> (long) image.getWidth() * image.getHeight()).sum();
        long budget = Math.min(8_388_608L, BetterHudTextures.MAX_PIXELS - pixels);
        Map<Integer, Integer> offsets = new HashMap<>();
        // 每种预乘色保留与原纹理相同的编号顺序，运行时只需查询起始偏移。
        for (int color : colors.stream().sorted().toList()) {
            if (color == 0xffffff) {
                continue;
            }
            if (offsets.size() >= BetterHudMapping.MAX_TINTS || textures.size() + count > BetterHudTextures.MAX_TEXTURES || pixels > budget) {
                this.logger.warn("BetterHud image tint budget exceeded. Remaining colors use the original texture");
                break;
            }
            offsets.put(color, textures.size());
            for (int i = 0; i < count; i++) {
                this.checkCancelled();
                textures.add(ImageUtils.multiplyColor(textures.get(i), color));
            }
            budget -= pixels;
        }
        return offsets;
    }

    private void font(String name, byte[] bytes) {
        Int2ObjectOpenHashMap<BetterHudMapping.Glyph> glyphs = new Int2ObjectOpenHashMap<>();
        List<Bitmap> bitmaps = new ArrayList<>();
        boolean splitter = false;
        boolean ordinary = false;
        try {
            JsonArray providers = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement element : providers) {
                JsonObject provider = element.getAsJsonObject();
                switch (provider.get("type").getAsString()) {
                    case "space", "minecraft:space" -> spaces(provider.getAsJsonObject("advances"), glyphs);
                    case "bitmap", "minecraft:bitmap" -> {
                        int ascent = Integer.parseInt(provider.get("ascent").getAsString());
                        int height = provider.has("height") ? Integer.parseInt(provider.get("height").getAsString()) : 8;
                        JsonArray rows = provider.getAsJsonArray("chars");
                        if (ascent == -9999 && height == -2 && singleton(rows) == IMAGE_START) {
                            splitter = true;
                        } else if (ascent <= -(1 << 23) && ascent > -(1 << 24)) {
                            bitmaps.add(new Bitmap(Key.of(provider.get("file").getAsString()), -ascent, height, rows, columns(rows)));
                        } else {
                            ordinary = true;
                        }
                    }
                }
            }
        } catch (RuntimeException exception) {
            this.logger.warn("Skipping invalid BetterHud font " + name + ". " + exception.getMessage());
            return;
        }

        if (splitter) {
            BetterHudMapping.Glyph initial = glyphs.get(SPACE_CENTER - 1);
            if (initial == null || initial.advance() != -1 || !bitmaps.isEmpty() || !this.spaceFont.isEmpty()) {
                throw new IllegalArgumentException("Invalid or ambiguous BetterHud global spacing font " + name);
            }
            this.spaceFont = name;
        } else if (bitmaps.isEmpty() && ordinary) {
            BetterHudMapping.Glyph space = glyphs.get(' ');
            if (space != null && space.advance() == 4 && glyphs.size() == 1) {
                if (!this.defaultFont.isEmpty()) {
                    throw new IllegalArgumentException("Ambiguous BetterHud default fonts " + this.defaultFont + " and " + name);
                }
                this.defaultFont = name;
            }
            return;
        } else {
            Set<Integer> sizes = headSizes(glyphs);
            if (bitmaps.isEmpty() && sizes.isEmpty()) {
                return;
            }
            // 全局间距字体可以排在所有图层之后。保留它的预算，超限只略过当前字体。
            int reserved = this.spaceFont.isEmpty() ? GLOBAL_SPACES : 0;
            long count = glyphs.size();
            for (Bitmap bitmap : bitmaps) {
                count += (long) bitmap.columns * bitmap.rows.size();
            }
            if (this.fonts.size() >= BetterHudMapping.MAX_FONTS - (reserved > 0 ? 1 : 0)
                    || this.glyphCount + count + reserved > BetterHudMapping.MAX_GLYPHS) {
                this.logger.warn("Skipping BetterHud font " + name + " because the font or glyph budget is exhausted");
                return;
            }
            for (int pixel : sizes) {
                this.headFonts.computeIfAbsent(pixel, key -> new ArrayList<>()).add(name);
            }
            this.layout(name, bitmaps, glyphs, sizes);
        }
        this.glyphCount += glyphs.size();
        this.fonts.put(name, glyphs);
    }

    private static void spaces(JsonObject advances, Int2ObjectOpenHashMap<BetterHudMapping.Glyph> glyphs) {
        for (Map.Entry<String, JsonElement> entry : advances.entrySet()) {
            String character = entry.getKey();
            int code = character.codePointAt(0);
            if (character.length() != Character.charCount(code)) {
                throw new IllegalArgumentException("Invalid BetterHud spacing character");
            }
            glyphs.putIfAbsent(code, spacing(Integer.parseInt(entry.getValue().getAsString())));
        }
    }

    private static BetterHudMapping.Glyph spacing(int advance) {
        return new BetterHudMapping.Glyph(
                -1,
                advance,
                0,
                0,
                0,
                0,
                -1
        );
    }

    private static int singleton(JsonArray rows) {
        if (rows.size() != 1) {
            return -1;
        }
        String row = rows.get(0).getAsString();
        return row.codePointCount(0, row.length()) == 1 ? row.codePointAt(0) : -1;
    }

    private static int columns(JsonArray rows) {
        int columns = 0;
        for (JsonElement element : rows) {
            String row = element.getAsString();
            int length = row.codePointCount(0, row.length());
            if (length == 0 || columns != 0 && length != columns) {
                return 0;
            }
            columns = length;
        }
        return columns;
    }

    private void layout(String name, List<Bitmap> bitmaps, Int2ObjectOpenHashMap<BetterHudMapping.Glyph> glyphs, Set<Integer> sizes) {
        boolean text = glyphs.containsKey(' ');
        Map<Key, Integer> pixels = sizes.isEmpty() ? Map.of() : this.headPixels(bitmaps, sizes);
        int nominal = text ? bitmaps.stream().filter(bitmap -> !bitmap.inline() && bitmap.columns > 0 && bitmap.height > 0)
                .mapToInt(Bitmap::height).min().orElse(8) : 0;
        int failures = 0;
        int duplicates = 0;
        for (Bitmap bitmap : bitmaps) {
            this.checkCancelled();
            try {
                if (pixels.getOrDefault(bitmap.file, 0) == bitmap.height && bitmap.height > 0 && bitmap.inline()) {
                    int code = singleton(bitmap.rows);
                    if (glyphs.putIfAbsent(code, spacing(bitmap.height + 1)) == null) {
                        this.heads.add(new HeadRow(name, bitmap, code));
                    }
                    continue;
                }
                duplicates += this.bitmap(bitmap, text && !bitmap.inline() ? nominal : 0, glyphs);
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (IOException | RuntimeException exception) {
                if (failures++ == 0) {
                    this.logger.warn("Skipping BetterHud bitmap " + bitmap.file + " in " + name + ". " + exception.getMessage());
                }
            }
        }
        if (failures > 1) {
            this.logger.warn("Skipped " + failures + " BetterHud bitmap providers in " + name);
        }
        if (duplicates > 0) {
            this.logger.warn("Skipped " + duplicates + " duplicate BetterHud glyphs in " + name + ". Keeping the first definition");
        }
    }

    private static Set<Integer> headSizes(Int2ObjectOpenHashMap<BetterHudMapping.Glyph> glyphs) {
        // 449 会跨字体复用整张脸。即便本字体没有位图，仍会声明三种回退间距。
        if (glyphs.size() < 3 || glyphs.containsKey(' ')) {
            return Set.of();
        }
        Set<Integer> gaps = new HashSet<>();
        for (BetterHudMapping.Glyph glyph : glyphs.values()) {
            if (glyph.advance() < 0) {
                gaps.add(glyph.advance());
            }
        }
        if (!gaps.contains(-1)) {
            return Set.of();
        }
        Set<Integer> sizes = new HashSet<>();
        for (int gap : gaps) {
            int pixel = -gap - 1;
            if (pixel > 0 && pixel <= 8191 / 7 && gaps.contains(-8 * pixel - 1)) {
                sizes.add(pixel);
            }
        }
        return sizes;
    }

    private Map<Key, Integer> headPixels(List<Bitmap> bitmaps, Set<Integer> sizes) {
        Map<Key, Integer> result = new HashMap<>();
        for (Bitmap bitmap : bitmaps) {
            int pixel = bitmap.height;
            if (!sizes.contains(pixel) || !bitmap.inline() || result.containsKey(bitmap.file) || this.imageFiles.contains(bitmap.file.value())) {
                continue;
            }
            try {
                BufferedImage source = this.bitmaps.source(bitmap.file);
                if (source.getWidth() == pixel && source.getHeight() == pixel) {
                    result.put(bitmap.file, white(source) ? pixel : 0);
                }
            } catch (IOException | IllegalArgumentException ignored) {
                // 由正常的位图加载路径报告损坏的贴图。
            }
        }
        return result;
    }

    private void finishHeads(Map<String, Set<Integer>> selfHeads) {
        if (this.heads.isEmpty()) {
            return;
        }
        // 先分配普通 HUD 的组。缺少授权的行只保留间距，不生成图片或模型。
        Map<Integer, Set<Integer>> shared = new HashMap<>();
        boolean warned = false;
        for (HeadRow row : this.heads) {
            this.checkCancelled();
            Bitmap bitmap = row.bitmap;
            if (this.headFonts.get(bitmap.height).size() > 1) {
                shared.computeIfAbsent(bitmap.height, key -> new HashSet<>()).add(row.code);
            }
            if (!selfHeads.getOrDefault(row.font, Set.of()).contains(bitmap.height)) {
                continue;
            }
            BetterHudShader shader = this.shaders.get(bitmap.layout());
            if (shader == null || shader.opacity() <= 0 || shader.x().scale() <= 0 || shader.y().scale() <= 0) {
                continue;
            }
            Group key = new Group(
                    shader.guiX(),
                    shader.guiY(),
                    shader.layer(),
                    Kind.HEAD,
                    shader.y().scale(),
                    shader.x().scale(),
                    shader.x().pivot(),
                    shader.opacity()
            );
            int group = this.groups.getOrDefault(key, this.groups.size());
            if (group >= BetterHudMapping.MAX_GROUPS) {
                if (!warned) {
                    this.logger.warn("BetterHud layout group budget exhausted. Skipping excess player heads");
                    warned = true;
                }
                continue;
            }
            this.groups.putIfAbsent(key, group);
            this.fonts.get(row.font).put(row.code, new BetterHudMapping.Glyph(
                    group,
                    bitmap.height + 1,
                    0,
                    shader.y().position(bitmap.y()),
                    (int) Math.round(8.0 * bitmap.height * shader.x().scale()),
                    (int) Math.round(8.0 * bitmap.height * shader.y().scale()),
                    -1
            ));
        }
        shared.forEach(this::sharedAdvances);
    }

    private void sharedAdvances(int pixel, Set<Integer> codes) {
        // 缺行时仅补步进，不能借用其他字体的头像权限或覆盖本字体的普通图标。
        BetterHudMapping.Glyph advance = spacing(pixel + 1);
        for (String font : this.headFonts.get(pixel)) {
            this.checkCancelled();
            Map<Integer, BetterHudMapping.Glyph> target = this.fonts.get(font);
            for (int code : codes) {
                if (this.glyphCount >= BetterHudMapping.MAX_GLYPHS) {
                    return;
                }
                if (target.putIfAbsent(code, advance) == null) {
                    this.glyphCount++;
                }
            }
        }
    }

    private static boolean white(BufferedImage source) {
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                if (source.getRGB(x, y) != 0xffffffff) {
                    return false;
                }
            }
        }
        return true;
    }

    private int bitmap(Bitmap bitmap, int nominal, Int2ObjectOpenHashMap<BetterHudMapping.Glyph> glyphs) throws IOException {
        BufferedImage source = this.bitmaps.source(bitmap.file);
        int rows = bitmap.rows.size();
        int columns = bitmap.columns;
        if (columns == 0 || source.getWidth() % columns != 0 || source.getHeight() % rows != 0) {
            throw new IllegalArgumentException("Invalid bitmap dimensions");
        }
        int cellWidth = source.getWidth() / columns;
        int cellHeight = source.getHeight() / rows;
        BetterHudShader shader = this.shaders.get(bitmap.layout());
        boolean visible = shader != null && shader.opacity() > 0 && shader.x().scale() > 0 && shader.y().scale() > 0 && bitmap.height > 0;
        int group = -1;
        int y = 0;
        Group key = null;
        if (visible) {
            // 字库的混合行高共享基线。逆转 BetterHud 的 ascent 补偿后再应用图层缩放。
            if (nominal > 0) {
                int baseline = bitmap.height - (bitmap.height - 8) / 4 - nominal;
                y = shader.y().position(bitmap.y() + baseline);
            }
            double scale = nominal == 0 ? 1 : nominal / 8.0 * shader.y().scale();
            key = new Group(
                    shader.guiX(),
                    shader.guiY(),
                    shader.layer(),
                    nominal == 0 ? Kind.IMAGE : Kind.TEXT,
                    scale,
                    shader.x().scale(),
                    shader.x().pivot(),
                    shader.opacity()
            );
            int index = this.groups.getOrDefault(key, this.groups.size());
            if (index < BetterHudMapping.MAX_GROUPS) {
                group = index;
            }
        }

        int duplicates = 0;
        boolean textureLimit = false;
        for (int row = 0; row < rows; row++) {
            String characters = bitmap.rows.get(row).getAsString();
            for (int column = 0, offset = 0; column < columns; column++) {
                if ((column & 255) == 0) {
                    this.checkCancelled();
                }
                int code = characters.codePointAt(offset);
                offset += Character.charCount(code);
                if (code == 0 || code == ' ' && nominal > 0) {
                    continue;
                }
                // 先确认字符可用，重复定义不能修改空格所属的组，也不能注册孤立纹理。
                if (glyphs.containsKey(code)) {
                    duplicates++;
                    continue;
                }
                Glyph cell = bitmap.cell(source, column, row, cellWidth, cellHeight);
                int advance = (int) cell.advance();
                BetterHudMapping.Glyph value;
                if (group < 0 || cell.actualWidth() == 0) {
                    value = spacing(advance);
                } else if (nominal > 0) {
                    value = new BetterHudMapping.Glyph(
                            group,
                            advance,
                            0,
                            y,
                            advance - 1,
                            nominal,
                            -1
                    );
                    BetterHudMapping.Glyph space = glyphs.get(' ');
                    if (space.group() == -1) {
                        glyphs.put(' ', new BetterHudMapping.Glyph(
                                group,
                                space.advance(),
                                0,
                                y,
                                space.advance(),
                                nominal,
                                -1
                        ));
                    }
                } else {
                    BetterHudBitmaps.Region region = this.bitmaps.crop(cell);
                    if (region == null) {
                        textureLimit = true;
                        glyphs.put(code, spacing(advance));
                        continue;
                    }
                    double ratio = (double) bitmap.height / cellHeight;
                    int left = (int) Math.round(region.left() * ratio);
                    int top = shader.y().position(bitmap.y() + region.top() * ratio);
                    int width = (int) Math.round(region.width() * ratio * shader.x().scale());
                    int height = (int) Math.round(region.height() * ratio * shader.y().scale());
                    value = new BetterHudMapping.Glyph(
                            group,
                            advance,
                            left,
                            top,
                            width,
                            height,
                            region.texture()
                    );
                }
                glyphs.put(code, value);
                if (value.group() == this.groups.size()) {
                    this.groups.put(key, group);
                }
            }
        }
        if (shader == null || visible && group < 0) {
            throw new IllegalArgumentException("Unknown or over-budget BetterHud layout " + bitmap.layout() + ", keeping advances only");
        }
        if (textureLimit) {
            throw new IllegalArgumentException("BetterHud texture limit exceeded, keeping advances for skipped textures");
        }
        return duplicates;
    }

    private record HeadRow(String font, Bitmap bitmap, int code) {
    }

    private record Bitmap(Key file, int encoded, int height, JsonArray rows, int columns) {

        Glyph cell(BufferedImage source, int column, int row, int cellWidth, int cellHeight) {
            return new Glyph(
                    source,
                    column * cellWidth,
                    row * cellHeight,
                    cellWidth,
                    cellHeight,
                    this.height,
                    -this.encoded,
                    0
            );
        }

        int layout() {
            return (this.encoded >> 13) - 1024;
        }

        int y() {
            return (this.encoded & 8191) - 4095;
        }

        boolean inline() {
            int code = singleton(this.rows);
            return code > IMAGE_START && code < SPACE_CENTER;
        }
    }
}
