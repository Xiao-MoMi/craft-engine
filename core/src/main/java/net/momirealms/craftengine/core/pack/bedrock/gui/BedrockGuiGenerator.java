package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.momirealms.craftengine.bedrock.BedrockPackLayout;
import net.momirealms.craftengine.bedrock.text.FontData;
import net.momirealms.craftengine.bedrock.text.FontGlyph;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.pack.bedrock.hud.BetterHudPack;
import net.momirealms.craftengine.core.pack.bedrock.scoreboard.BedrockSidebarGenerator;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BedrockGuiGenerator {
    private BedrockGuiGenerator() {
    }

    public static void write(JavaResourcePack resources, Path root, boolean pocketClassicMenus) throws IOException {
        BufferedImage background;
        // 六种行数只改变裁剪区域，共用一次读取、解码后的原始容器背景。
        try (InputStream input = resources.openResource("assets/minecraft/textures/gui/container/generic_54.png")) {
            if (input == null) {
                throw new IOException("Missing Java container background generic_54.png");
            }
            background = ClientPngReader.read(input);
        }
        BedrockGuiWriter ui = new BedrockGuiWriter(BedrockTitleLayers.hasImages(root), pocketClassicMenus);
        for (int rows = 1; rows <= 6; rows++) {
            BufferedImage image = new BufferedImage(176, 114 + rows * 18, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            try {
                drawContainer(background, graphics, rows);
            } finally {
                graphics.dispose();
            }
            String texture = "textures/ce/gui/container_" + rows;
            Path file = root.resolve(texture + ".png");
            ImageUtils.writePng(image, file);
            ui.add(rows, texture);
        }
        ui.write(root);
    }

    public static void writeHud(
            JavaResourcePack resources,
            Path root,
            Path data,
            FontData fonts,
            boolean javaPlayerList,
            @Nullable BetterHudPack betterHud
    ) throws IOException {
        Path ui = Files.createDirectories(root.resolve("ui"));
        boolean images = BedrockTitleLayers.hasImages(root);
        if (Config.bedrockTooltipUseJavaLayout()) {
            boolean tooltipLayers = images || hasNegativeSpaces(fonts);
            BedrockTooltipTextures textures = BedrockTooltipTextures.write(resources, root, data, tooltipLayers);
            if (textures.styleCount() > 0 || textures.fallbackId() != null) {
                GsonHelper.writeJsonFile(BedrockTooltipUi.create(textures, tooltipLayers), root.resolve(BedrockPackLayout.UI_COMMON));
            }
        }
        JsonObject hud = new JsonObject();
        hud.addProperty("namespace", "hud");
        BedrockSidebarGenerator.write(resources, root, data.resolve(BedrockPackLayout.SCOREBOARD), Config.bedrockScoreboard(), hud, images);
        boolean javaBossBars = Config.bedrockBossBarUseJavaLayout();
        if (javaBossBars || betterHud != null) {
            JsonObject styles = new JsonObject();
            if (javaBossBars) {
                BedrockBossBars.write(resources, root, styles, hud, images);
            } else {
                styles.addProperty("use_java_layout", false);
            }
            if (betterHud != null) {
                styles.add("better_hud", BedrockBetterHud.write(root, betterHud));
            }
            GsonHelper.writeJsonFile(styles, data.resolve(BedrockPackLayout.BOSS_BARS));
        }
        BedrockTitle.add(hud, Config.bedrockTitleLayer(), images, betterHud);
        if (Config.bedrockChatUseJavaLayout()) {
            BedrockChat.write(ui, hud, images);
        }
        if (javaPlayerList) {
            BedrockPlayerList.write(resources, root, hud, images);
        }
        GsonHelper.writeJsonFile(hud, ui.resolve("hud_screen.json"));
    }

    private static boolean hasNegativeSpaces(FontData fonts) {
        for (FontData.Font font : fonts.fonts().values()) {
            for (Int2ObjectMap.Entry<FontGlyph> glyph : Int2ObjectMaps.fastIterable(font.mappedGlyphs())) {
                if (!glyph.getValue().visible() && font.advance(glyph.getIntKey(), false) < 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void drawContainer(BufferedImage image, Graphics2D graphics, int rows) {
        int split = rows * 18 + 17;
        int width = image.getWidth() * 176 / 256;
        int sourceSplit = image.getHeight() * split / 256;
        int sourceBottom = image.getHeight() * 126 / 256;
        int sourceEnd = image.getHeight() * 222 / 256;
        graphics.drawImage(image, 0, 0, 176, split, 0, 0, width, sourceSplit, null);
        graphics.drawImage(image, 0, split, 176, split + 96, 0, sourceBottom, width, sourceEnd, null);
    }
}
