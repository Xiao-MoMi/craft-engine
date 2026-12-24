package net.momirealms.craftengine.bedrock.geyser.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.momirealms.craftengine.bedrock.*;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.locale.GeyserTranslationManager;
import net.momirealms.craftengine.bedrock.geyser.locale.minecraft.GeyserLanguageData;
import net.momirealms.craftengine.bedrock.geyser.locale.minecraft.GeyserTranslations;
import net.momirealms.craftengine.bedrock.geyser.scoreboard.SidebarProfiles;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.FontData;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public record GeyserExtensionData(
        GeyserGlyphData glyphs,
        GeyserLanguageData languages,
        SidebarProfiles scoreboard,
        boolean javaPlayerList,
        int playerListRefreshTicks,
        boolean forceJavaTitleLayout,
        boolean chatImages,
        boolean pocketClassicMenus,
        Map<String, Integer> verticalOffsets,
        Map<String, String> tooltipStyles,
        Path clientPack,
        GeyserPackMetadata sharedPack,
        GeyserPackMetadata viewerPack
) {
    public record Startup(
            GeyserExtensionData runtime,
            GeyserRegistrationPlan items,
            GeyserRegistrationPlan blocks,
            @Nullable Path modelHeadCache,
            @Nullable byte[] displays,
            @Nullable JsonObject displayHeads,
            @Nullable JsonObject elytraVariants,
            @Nullable JsonObject nativeModels,
            @Nullable JsonObject soundMappings,
            @Nullable JsonObject bossBars
    ) {

        public boolean hudUsesViewerHead() {
            JsonObject hud = this.bossBars == null ? null : this.bossBars.getAsJsonObject("better_hud");
            return hud != null && hud.has("viewer_head") && hud.get("viewer_head").getAsBoolean();
        }

        @Nullable
        public JsonObject modelDisplays() {
            if (this.displays == null) {
                return null;
            }
            return JsonParser.parseReader(new InputStreamReader(new ByteArrayInputStream(this.displays), StandardCharsets.UTF_8)).getAsJsonObject();
        }

        public void prepareDisplayHeads(@Nullable JsonObject displays) {
            if (this.displayHeads != null && displays != null) {
                this.items.headModels().prepareDisplayHeads(this.displayHeads, requireField(displays, "head_controllers").getAsJsonObject());
            }
        }
    }

    public static Startup read(Path path, Path cacheDirectory) throws IOException {
        try (ZipFile archive = new ZipFile(path.toFile())) {
            JsonObject title = readTitle(archive);
            GeyserRegistrationPlan items = readPlan(archive, RegistrationPlanKind.ITEM);
            Path playerHeads = path.resolveSibling(PlayerHeadList.FILE_NAME);
            Path modelHeadCache = null;
            try {
                items.loadPlayerHeads(playerHeads);
                modelHeadCache = cacheDirectory.resolve("model_heads");
            } catch (IOException exception) {
                if (!(exception instanceof NoSuchFileException)) {
                    GeyserTranslationManager.warn("extension.player_heads_failed", exception, playerHeads);
                }
            }
            GeyserRegistrationPlan blocks = readPlan(archive, RegistrationPlanKind.BLOCK);
            byte[] displays = readDisplays(archive);
            JsonObject displayHeads = readJson(archive, BedrockPackLayout.DISPLAY_HEADS);
            JsonObject elytra = readJson(archive, BedrockPackLayout.ELYTRA_VARIANTS);
            JsonObject nativeModels = readJson(archive, BedrockPackLayout.NATIVE_MODELS);
            JsonObject sounds = readJson(archive, BedrockPackLayout.SOUND_MAPPINGS);
            JsonObject bossBars = readJson(archive, BedrockPackLayout.BOSS_BARS);
            boolean forceJavaTitleLayout = requireField(title, BedrockPackLayout.FORCE_JAVA_LAYOUT).getAsBoolean();
            boolean chatImages = title.has(BedrockPackLayout.CHAT_IMAGES) && title.get(BedrockPackLayout.CHAT_IMAGES).getAsBoolean();
            boolean pocketClassicMenus = requireField(title, BedrockPackLayout.POCKET_CLASSIC_MENUS).getAsBoolean();
            Map<String, Integer> verticalOffsets = readVerticalOffsets(title);
            GeyserGlyphData glyphs = readFonts(archive, verticalOffsets);
            GeyserLanguageData languages = GeyserTranslations.parse(readJson(archive, BedrockPackLayout.TRANSLATIONS));
            SidebarProfiles scoreboard = SidebarProfiles.parse(readJson(archive, BedrockPackLayout.SCOREBOARD));
            boolean javaPlayerList = title.has(BedrockPackLayout.JAVA_PLAYER_LIST) && title.get(BedrockPackLayout.JAVA_PLAYER_LIST).getAsBoolean();
            int refreshTicks = javaPlayerList ? Math.max(1, requireField(title, BedrockPackLayout.PLAYER_LIST_REFRESH_TICKS).getAsInt()) : 1;
            GeyserPackMetadata sharedPack = readPack(archive, BedrockPackLayout.SHARED_PACK, BedrockPackLayout.SHARED_PACK_ICON);
            GeyserPackMetadata viewerPack = readPack(archive, BedrockPackLayout.VIEWER_PACK, BedrockPackLayout.VIEWER_PACK_ICON);
            GeyserExtensionData runtime = new GeyserExtensionData(
                    glyphs,
                    languages,
                    scoreboard,
                    javaPlayerList,
                    refreshTicks,
                    forceJavaTitleLayout,
                    chatImages,
                    pocketClassicMenus,
                    verticalOffsets,
                    readTooltipStyles(readJson(archive, BedrockPackLayout.TOOLTIP_STYLES)),
                    extractClientPack(archive, cacheDirectory),
                    sharedPack,
                    viewerPack
            );
            return new Startup(
                    runtime,
                    items,
                    blocks,
                    modelHeadCache,
                    displays,
                    displayHeads,
                    elytra,
                    nativeModels,
                    sounds,
                    bossBars
            );
        } catch (GeyserRegistrationPlan.FormatException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            String message = "Failed to load " + path + ". " + exception.getMessage()
                    + " Update CraftEngine and the CraftEngine Geyser extension together, then regenerate the .cedata file.";
            throw new IOException(message, exception);
        }
    }

    private static JsonObject readTitle(ZipFile archive) throws IOException {
        JsonObject title = readJson(archive, BedrockPackLayout.TITLE);
        JsonPrimitive expected = new JsonPrimitive(BedrockPackLayout.CURRENT_UI_VERSION);
        JsonElement version = title == null ? null : title.get(BedrockPackLayout.UI_VERSION);
        if (!expected.equals(version)) {
            String found = version == null ? "missing" : version.toString();
            throw new IOException("Incompatible Bedrock UI data. Expected ui_version " + expected + ", found " + found + ".");
        }
        return title;
    }

    private static GeyserPackMetadata readPack(ZipFile archive, String file, String icon) throws IOException {
        JsonObject metadata = readJson(archive, file);
        if (metadata == null) {
            throw new IOException("Missing " + file);
        }
        BedrockPackMetadata pack = new BedrockPackMetadata(requireField(metadata, "name").getAsString(), requireField(metadata, "description").getAsString());
        ZipEntry entry = archive.getEntry(icon);
        return new GeyserPackMetadata(pack, entry == null ? null : readBytes(archive, entry));
    }

    public static JsonElement requireField(JsonObject object, String name) {
        JsonElement value = object.get(name);
        if (value == null || value.isJsonNull()) {
            throw new IllegalArgumentException("Missing .cedata field " + name);
        }
        return value;
    }

    private static GeyserRegistrationPlan readPlan(ZipFile archive, RegistrationPlanKind kind) throws IOException {
        ZipEntry entry = archive.getEntry(kind.file());
        if (entry == null) {
            throw new IOException("Missing " + kind.file());
        }
        return new GeyserRegistrationPlan(kind, readBytes(archive, entry));
    }

    private static byte[] readBytes(ZipFile archive, ZipEntry entry) throws IOException {
        try (DataInputStream input = new DataInputStream(archive.getInputStream(entry))) {
            byte[] utf8 = new byte[Math.toIntExact(entry.getSize())];
            input.readFully(utf8);
            return utf8;
        }
    }

    @Nullable
    private static byte[] readDisplays(ZipFile archive) throws IOException {
        ZipEntry entry = archive.getEntry(BedrockPackLayout.MODEL_DISPLAYS);
        if (entry == null) {
            return null;
        }
        byte[] utf8 = readBytes(archive, entry);
        try (JsonReader reader = new JsonReader(new InputStreamReader(new ByteArrayInputStream(utf8), StandardCharsets.UTF_8))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                throw new IOException("Expected an object in " + entry.getName());
            }
            reader.skipValue();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing data in " + entry.getName());
            }
        }
        return utf8;
    }

    private static Path extractClientPack(ZipFile archive, Path cacheDirectory) throws IOException {
        ZipEntry entry = archive.getEntry(BedrockPackFiles.CLIENT_PACK);
        if (entry == null) {
            throw new IOException("Missing " + BedrockPackFiles.CLIENT_PACK);
        }
        Files.createDirectories(cacheDirectory);
        Path pack = cacheDirectory.resolve(BedrockPackFiles.CLIENT_PACK);
        String expected = BedrockPackFiles.readDigest(archive, BedrockPackFiles.CLIENT_SHA256);
        if (Files.isRegularFile(pack) && Files.size(pack) == entry.getSize() && expected.equals(BedrockPackFiles.sha256(pack))) {
            return pack;
        }
        Path temporary = Files.createTempFile(cacheDirectory, "client-", ".tmp");
        try {
            MessageDigest digest = BedrockPackFiles.sha256();
            try (InputStream input = new DigestInputStream(archive.getInputStream(entry), digest)) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            if (!expected.equals(HexFormat.of().formatHex(digest.digest()))) {
                throw new IOException("Checksum mismatch for " + BedrockPackFiles.CLIENT_PACK);
            }
            return Files.move(temporary, pack, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static GeyserGlyphData readFonts(ZipFile archive, Map<String, Integer> verticalOffsets) throws IOException {
        ZipEntry entry = archive.getEntry(BedrockPackLayout.FONTS);
        if (entry == null) {
            throw new IOException("Missing " + BedrockPackLayout.FONTS + "; regenerate the Bedrock pack");
        }
        try (JsonReader reader = new JsonReader(new InputStreamReader(archive.getInputStream(entry), StandardCharsets.UTF_8))) {
            reader.setStrictness(Strictness.LENIENT);
            FontData fonts = FontData.read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing data in " + entry.getName());
            }
            return new GeyserGlyphData(fonts, verticalOffsets);
        }
    }

    @Nullable
    private static JsonObject readJson(ZipFile archive, String name) throws IOException {
        ZipEntry entry = archive.getEntry(name);
        if (entry == null) {
            return null;
        }
        try (Reader reader = new InputStreamReader(archive.getInputStream(entry), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("Invalid extension data entry: " + entry.getName(), exception);
        }
    }

    private static Map<String, String> readTooltipStyles(@Nullable JsonObject styles) {
        if (styles == null || styles.isEmpty()) {
            return Map.of();
        }
        Map<String, String> prefixes = HashMap.newHashMap(styles.size());
        for (Map.Entry<String, JsonElement> entry : styles.entrySet()) {
            JsonElement value = entry.getValue();
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                double id = value.getAsDouble();
                if (id >= 1 && id <= BedrockTooltip.MAX_STYLES && id == (int) id) {
                    prefixes.put(entry.getKey(), BedrockTooltip.prefix((int) id));
                }
            }
        }
        return Map.copyOf(prefixes);
    }

    private static Map<String, Integer> readVerticalOffsets(JsonObject title) {
        Map<String, Integer> offsets = new HashMap<>();
        requireField(title, BedrockPackLayout.TEXT_VERTICAL_OFFSETS).getAsJsonObject().asMap().forEach((font, value) -> offsets.put(font, value.getAsInt()));
        return Map.copyOf(offsets);
    }
}
