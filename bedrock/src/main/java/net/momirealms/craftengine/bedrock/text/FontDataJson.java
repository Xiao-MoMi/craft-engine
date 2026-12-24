package net.momirealms.craftengine.bedrock.text;

import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import it.unimi.dsi.fastutil.floats.FloatArrays;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;

import java.io.IOException;
import java.util.*;

final class FontDataJson extends TypeAdapter<FontData> {
    static final FontDataJson INSTANCE = new FontDataJson();
    private static final int VERSION = 3;

    @Override
    public void write(JsonWriter writer, FontData data) throws IOException {
        writer.beginObject();
        writer.name("version").value(VERSION);
        if (!data.guiImages().isEmpty()) {
            writer.name("gui_images").beginObject();
            for (String font : new TreeSet<>(data.guiImages().keySet())) {
                writer.name(font).beginObject();
                for (Int2ObjectMap.Entry<String> image : Int2ObjectMaps.fastIterable(data.guiImages().get(font))) {
                    writer.name(Integer.toHexString(image.getIntKey())).value(image.getValue());
                }
                writer.endObject();
            }
            writer.endObject();
        }
        writer.name("width_pages");
        Map<String, int[]> references = writeWidthPages(writer, data.fonts());
        writer.name("fonts").beginObject();
        for (Map.Entry<String, FontData.Font> entry : data.fonts().entrySet()) {
            writer.name(entry.getKey()).beginObject();
            writer.name("pages").beginArray();
            for (int number : references.get(entry.getKey())) {
                writer.value(number);
            }
            writer.endArray();
            if (entry.getValue().nativeFallback) {
                writer.name("native_fallback").value(true);
            }
            FontData.Font font = entry.getValue();
            BitSet unicode = font.hudUnicode;
            if (unicode != null) {
                writeRanges(writer.name("hud_unicode_ranges"), unicode);
            }
            if (!font.rendering.fallback.isEmpty()) {
                writeRanges(writer.name("identity_fallback_ranges"), font.rendering.fallback);
            }
            if (!font.rendering.shifts.isEmpty()) {
                writeRanges(writer.name("shift_ranges"), font.rendering.shifts);
            }
            if (!font.rendering.glyphImages.isEmpty()) {
                writeRanges(writer.name("glyph_image_ranges"), font.rendering.glyphImages);
            }
            writer.name("rendering");
            writeRendering(writer, font.rendering.mapped);
            writer.endObject();
        }
        writer.endObject();
        writer.endObject();
    }

    private static void writeRanges(JsonWriter writer, BitSet ranges) throws IOException {
        writer.beginArray();
        for (int start = ranges.nextSetBit(0); start >= 0;) {
            int end = ranges.nextClearBit(start);
            writer.value(start).value(end);
            start = ranges.nextSetBit(end);
        }
        writer.endArray();
    }

    private static void readRanges(JsonReader reader, BitSet ranges) throws IOException {
        reader.beginArray();
        while (reader.hasNext()) {
            int start = reader.nextInt();
            int end = reader.nextInt();
            if (start < 0 || end < start || end > Character.MAX_CODE_POINT + 1) {
                throw new IllegalArgumentException("Invalid font codepoint range");
            }
            ranges.set(start, end);
        }
        reader.endArray();
    }

    private static Map<String, int[]> writeWidthPages(JsonWriter writer, Map<String, FontData.Font> fonts) throws IOException {
        writer.beginArray();
        Object2IntOpenHashMap<FontData.WidthPage> ids = new Object2IntOpenHashMap<>();
        ids.defaultReturnValue(-1);
        Map<String, int[]> references = new LinkedHashMap<>();
        for (Map.Entry<String, FontData.Font> entry : fonts.entrySet()) {
            Int2ObjectMap<FontData.WidthPage> pages = entry.getValue().pages;
            int[] keys = pages.keySet().toIntArray();
            IntArrays.quickSort(keys);
            int[] pairs = new int[keys.length * 2];
            for (int i = 0; i < keys.length; i++) {
                FontData.WidthPage page = pages.get(keys[i]);
                int next = ids.size();
                int id = ids.putIfAbsent(page, next);
                if (id == -1) {
                    id = next;
                    page.write(writer);
                }
                pairs[i * 2] = keys[i];
                pairs[i * 2 + 1] = id;
            }
            references.put(entry.getKey(), pairs);
        }
        writer.endArray();
        return references;
    }

    private static void writeRendering(JsonWriter writer, Int2ObjectMap<FontGlyph> glyphs) throws IOException {
        writer.beginObject();
        for (Int2ObjectMap.Entry<FontGlyph> glyph : Int2ObjectMaps.fastIterable(glyphs)) {
            int code = glyph.getIntKey();
            FontGlyph value = glyph.getValue();
            writer.name(Integer.toHexString(code)).beginObject();
            if (value.character() != code) {
                writer.name("character").value(value.character());
            }
            if (value.renderedAdvance() >= 0 || value.renderedAdvance() == FontGlyph.NATIVE_FALLBACK) {
                writer.name("rendered_advance").value(value.renderedAdvance());
            }
            if (value.bearing() != 0) {
                writer.name("bearing").value(value.bearing());
            }
            writer.endObject();
        }
        writer.endObject();
    }

    @Override
    public FontData read(JsonReader reader) throws IOException {
        if (reader.peek() == JsonToken.NULL) {
            throw new IllegalArgumentException("Missing craftengine/fonts.json; regenerate the Bedrock pack");
        }
        int version = -1;
        Map<String, Int2ObjectMap<String>> guiImages = new HashMap<>();
        List<FontData.WidthPage> pages = null;
        Map<String, Definition> definitions = null;
        reader.beginObject();
        while (reader.hasNext()) {
            switch (reader.nextName()) {
                case "version" -> {
                    version = reader.nextInt();
                    if (version != VERSION) {
                        throw new IllegalArgumentException("Unsupported craftengine/fonts.json version " + version + "; regenerate the Bedrock pack");
                    }
                }
                case "gui_images" -> {
                    reader.beginObject();
                    while (reader.hasNext()) {
                        String font = reader.nextName();
                        Int2ObjectMap<String> images = new Int2ObjectOpenHashMap<>();
                        reader.beginObject();
                        while (reader.hasNext()) {
                            int code = Integer.parseInt(reader.nextName(), 16);
                            String descriptor = reader.nextString();
                            if (!Character.isValidCodePoint(code) || !GuiGlyphImage.valid(descriptor)) {
                                throw new IllegalArgumentException("Invalid GUI image in " + font + " at U+" + Integer.toHexString(code));
                            }
                            images.put(code, descriptor);
                        }
                        reader.endObject();
                        guiImages.put(font, images);
                    }
                    reader.endObject();
                }
                case "width_pages" -> {
                    pages = new ArrayList<>();
                    ObjectOpenCustomHashSet<float[]> sharedBoldOffsets = new ObjectOpenCustomHashSet<>(FloatArrays.HASH_STRATEGY);
                    reader.beginArray();
                    while (reader.hasNext()) {
                        pages.add(FontData.WidthPage.read(reader, sharedBoldOffsets));
                    }
                    reader.endArray();
                }
                case "fonts" -> {
                    definitions = new LinkedHashMap<>();
                    reader.beginObject();
                    while (reader.hasNext()) {
                        definitions.put(reader.nextName(), readDefinition(reader));
                    }
                    reader.endObject();
                }
                default -> reader.skipValue();
            }
        }
        reader.endObject();
        if (version != VERSION || pages == null || definitions == null) {
            throw new IllegalArgumentException("Missing or unsupported craftengine/fonts.json; regenerate the Bedrock pack");
        }

        // fonts 和 width_pages 可以任意顺序出现。所有定义读取完成后再绑定共享的字宽页。
        Map<String, FontData.Font> fonts = new LinkedHashMap<>();
        for (Map.Entry<String, Definition> entry : definitions.entrySet()) {
            Definition definition = entry.getValue();
            FontData.Font font = new FontData.Font(definition.rendering, definition.hudUnicode, definition.nativeFallback);
            IntArrayList pairs = definition.pages;
            for (int i = 0; i < pairs.size(); i += 2) {
                font.pages.put(pairs.getInt(i), pages.get(pairs.getInt(i + 1)));
            }
            fonts.put(entry.getKey(), font);
        }
        return new FontData(fonts, guiImages);
    }

    private static Definition readDefinition(JsonReader reader) throws IOException {
        IntArrayList pages = null;
        BitSet hudUnicode = null;
        FontData.Rendering rendering = new FontData.Rendering();
        boolean hasRendering = false;
        boolean nativeFallback = false;
        reader.beginObject();
        while (reader.hasNext()) {
            switch (reader.nextName()) {
                case "native_fallback" -> nativeFallback = reader.nextBoolean();
                case "hud_unicode_ranges" -> {
                    hudUnicode = new BitSet();
                    readRanges(reader, hudUnicode);
                }
                case "identity_fallback_ranges" -> readRanges(reader, rendering.fallback);
                case "shift_ranges" -> readRanges(reader, rendering.shifts);
                case "glyph_image_ranges" -> readRanges(reader, rendering.glyphImages);
                case "pages" -> {
                    pages = new IntArrayList();
                    reader.beginArray();
                    while (reader.hasNext()) {
                        pages.add(reader.nextInt());
                    }
                    reader.endArray();
                }
                case "rendering" -> {
                    hasRendering = true;
                    reader.beginObject();
                    while (reader.hasNext()) {
                        int code = Integer.parseInt(reader.nextName(), 16);
                        rendering.put(code, readGlyph(reader, code));
                    }
                    reader.endObject();
                }
                default -> reader.skipValue();
            }
        }
        reader.endObject();
        if (pages == null || !hasRendering) {
            throw new IllegalArgumentException("Incomplete font definition in craftengine/fonts.json");
        }
        return new Definition(pages, rendering, hudUnicode, nativeFallback);
    }

    private static FontGlyph readGlyph(JsonReader reader, int code) throws IOException {
        int character = code;
        int advance = -1;
        int bearing = 0;
        reader.beginObject();
        while (reader.hasNext()) {
            switch (reader.nextName()) {
                case "character" -> character = reader.nextInt();
                case "rendered_advance" -> advance = reader.nextInt();
                case "bearing" -> bearing = reader.nextInt();
                default -> reader.skipValue();
            }
        }
        reader.endObject();
        return character == code && advance == FontGlyph.NATIVE_FALLBACK && bearing == 0
                ? FontGlyph.IDENTITY_FALLBACK : new FontGlyph(character, advance, bearing);
    }

    private record Definition(IntArrayList pages, FontData.Rendering rendering, BitSet hudUnicode, boolean nativeFallback) {
    }
}
