package net.momirealms.craftengine.core.pack.bedrock.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.text.PlayerListFrame;
import net.momirealms.craftengine.core.pack.bedrock.JavaResourcePack;
import net.momirealms.craftengine.core.util.ClientPngReader;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.ImageUtils;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static net.momirealms.craftengine.core.pack.bedrock.gui.BedrockTitleLayers.bind;
import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

public final class BedrockPlayerList {
    private static final String SOURCE = "ce_tab_data";

    private BedrockPlayerList() {
    }

    public static void write(JavaResourcePack resources, Path pack) throws IOException {
        Path path = pack.resolve("ui/hud_screen.json");
        JsonObject hud = GsonHelper.readJsonObjectFromFile(path);
        JsonObject templates = GsonHelper.readJsonFromResource("/bedrock/player_list/hud.json").getAsJsonObject();
        for (Map.Entry<String, JsonElement> template : templates.entrySet()) {
            hud.add(template.getKey(), template.getValue());
        }
        JsonArray data = hud.getAsJsonObject(SOURCE).getAsJsonArray("bindings");
        String marker = "('%." + PlayerListFrame.PREFIX.length() + "s' * #ce_wire)";
        bind(data, "(" + marker + " = '" + PlayerListFrame.PREFIX + "')", "#ce_active");
        for (String board : new String[]{"ce_tab_board", "ce_tab_touch_board@hud.ce_tab_board"}) {
            JsonArray bindings = hud.getAsJsonObject(board).getAsJsonArray("bindings");
            bindings.add(visibleTitle());
            bind(bindings, "(('^' + #ce_wire) - ('^' + ('%." + PlayerListFrame.BODY_START + "s' * #ce_wire)))", "#text");
        }
        writeRowBackgrounds(hud, pack);
        writePingGlyphs(resources, pack);
        JsonArray insert = new JsonArray();
        for (String control : new String[]{SOURCE, "ce_tab_keyboard", "ce_tab_touch", "ce_tab_touch_board"}) {
            insert.add(createObject(control + "@hud." + control, new JsonObject()));
        }
        JsonObject append = new JsonObject();
        append.addProperty("array_name", "controls");
        append.addProperty("operation", "insert_back");
        append.add("value", insert);
        hud.getAsJsonObject("root_panel").getAsJsonArray("modifications").add(append);
        GsonHelper.writeJsonFile(hud, path);
        GsonHelper.writeJsonFile(GsonHelper.readJsonFromResource("/bedrock/player_list/pause.json"), pack.resolve("ui/pause_screen.json"));
    }

    private static JsonObject visibleTitle() {
        JsonObject title = new JsonObject();
        title.addProperty("binding_name", "#player_list_title");
        title.addProperty("binding_name_override", "#ce_wire");
        title.addProperty("binding_condition", "visible");
        return title;
    }

    private static void writeRowBackgrounds(JsonObject hud, Path pack) throws IOException {
        JsonArray columns = hud.getAsJsonObject("ce_tab_columns").getAsJsonArray("controls");
        for (int i = 0; i < PlayerListFrame.RULER_COUNT; i++) {
            JsonObject ruler = new JsonObject();
            JsonArray bindings = new JsonArray();
            bindings.add(visibleTitle());
            int start = PlayerListFrame.ROW_PREFIX.length() + i * PlayerListFrame.RULER_BYTES;
            String before = "('%." + start + "s' * #ce_wire)";
            String after = "('%." + (start + PlayerListFrame.RULER_BYTES) + "s' * #ce_wire)";
            bind(bindings, "((('^' + " + after + ") - ('^' + " + before + ")) - '|')", "#text");
            ruler.add("bindings", bindings);
            if (i == 0) {
                hud.add("ce_tab_top@hud.ce_tab_ruler", ruler);
            } else {
                columns.add(createObject("ruler_" + i + (i == 1 ? "@hud.ce_tab_ruler" : "@hud.ce_tab_column"), ruler));
            }
        }
        BufferedImage pattern = new BufferedImage(64, PlayerListFrame.ROW_HEIGHT, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < pattern.getHeight() - 1; y++) {
            for (int x = 0; x < pattern.getWidth(); x++) {
                pattern.setRGB(x, y, 0x20ffffff);
            }
        }
        ImageUtils.writePng(pattern, pack.resolve("textures/ce/ui/tab_rows.png"));
    }

    private static void writePingGlyphs(JavaResourcePack resources, Path pack) throws IOException {
        Path file = pack.resolve("font/glyph_E2.png");
        BufferedImage spacers;
        try (InputStream input = Files.newInputStream(file)) {
            spacers = ClientPngReader.read(input);
        }
        BufferedImage page = new BufferedImage(spacers.getWidth(), spacers.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int cell = page.getWidth() / 16;
        Graphics2D graphics = page.createGraphics();
        try {
            graphics.drawImage(spacers, 0, 0, null);
            for (int level = 0; level < PlayerListFrame.PING_LEVELS; level++) {
                BufferedImage icon = pingIcon(resources, level);
                for (int inset = 0; inset < 2; inset++) {
                    int slot = (PlayerListFrame.PING_FIRST + inset * PlayerListFrame.PING_LEVELS + level) & 255;
                    int left = slot % 16 * cell + (cell - 10 - inset) / 2;
                    int top = slot / 16 * cell + cell / 2 - 4;
                    graphics.drawImage(icon, left + inset, top, 10, 8, null);
                    if (inset == 1) {
                        page.setRGB(left, top, 0x01000000);
                    }
                }
            }
        } finally {
            graphics.dispose();
        }
        ImageUtils.writePng(page, file);
    }

    private static BufferedImage pingIcon(JavaResourcePack resources, int level) throws IOException {
        String sprite = level == 0 ? "unknown" : Integer.toString(level);
        try (InputStream input = resources.openResource("assets/minecraft/textures/gui/sprites/icon/ping_" + sprite + ".png")) {
            if (input != null) {
                return ClientPngReader.read(input);
            }
        }
        // Java 1.20 and 1.20.1 still use the shared GUI atlas.
        try (InputStream input = resources.openResource("assets/minecraft/textures/gui/icons.png")) {
            if (input != null) {
                BufferedImage atlas = ClientPngReader.read(input);
                int scale = atlas.getWidth() / 256;
                if (scale > 0 && atlas.getHeight() >= 224 * scale) {
                    return atlas.getSubimage(0, (176 + (5 - level) * 8) * scale, 10 * scale, 8 * scale);
                }
            }
        }
        BufferedImage icon = new BufferedImage(10, 8, BufferedImage.TYPE_INT_ARGB);
        for (int bar = 0; bar < 5; bar++) {
            for (int y = 6 - bar; y < 8; y++) {
                icon.setRGB(2 * bar, y, bar < level ? 0xff88ee55 : 0xff555555);
            }
        }
        return icon;
    }
}
