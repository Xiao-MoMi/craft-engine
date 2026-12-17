package net.momirealms.craftengine.core.pack.bedrock.hud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.momirealms.craftengine.core.pack.mcmeta.Overlay;
import net.momirealms.craftengine.core.pack.mcmeta.Overlays;
import net.momirealms.craftengine.core.plugin.logger.PluginLogger;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record BetterHudShader(
        double guiX,
        double guiY,
        int layer,
        double opacity,
        Axis x,
        Axis y,
        int property
) {
    private static final String CORE = "assets/minecraft/shaders/core/";
    private static final String SWITCH = "switch(id){";
    private static final Pattern CONSTANT = Pattern.compile("(?m)^\\h*#define\\h+(HEIGHT_BIT|MAX_BIT|ADD_OFFSET)\\h+([^\\r\\n]+)");
    private static final String NUMBER = "-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?";
    private static final Pattern LAYOUT = Pattern.compile("case(?<id>\\d+):"
            + "(?:property=(?<property>\\d+);)?"
            + "(?:opacity=(?<opacity>" + NUMBER + ");)?"
            + scale("x") + scale("y")
            + "(?:xGui=ui\\.x\\*(?<guiX>" + NUMBER + ")/100\\.0;)?"
            + "(?:yGui=ui\\.y\\*(?<guiY>" + NUMBER + ")/100\\.0;)?"
            + "(?:layer=(?<layer>-?\\d+);)?(?:outline=true;)?break;");

    static Map<Integer, BetterHudShader> read(Map<String, byte[]> resources, PluginLogger logger, int staticGuiScale) {
        Set<String> targets = new HashSet<>();
        byte[] metadata = resources.get("pack.mcmeta");
        if (metadata != null) {
            JsonObject root = JsonParser.parseString(new String(metadata, StandardCharsets.UTF_8)).getAsJsonObject();
            int format = root.getAsJsonObject("pack").get("pack_format").getAsInt();
            for (Overlay overlay : new Overlays(root).overlays()) {
                if (overlay.directory().startsWith("betterhud_") && overlay.minVersion().major() <= format && overlay.maxVersion().major() >= format) {
                    targets.add(overlay.directory() + "/");
                }
            }
            if (targets.isEmpty()) {
                if (!resources.containsKey(CORE + "rendertype_text.vsh") && !resources.containsKey(CORE + "text.vsh")) {
                    throw new IllegalArgumentException("No BetterHud shader overlay for pack format " + format);
                }
                targets.add("");
            }
        }

        Map<Integer, BetterHudShader> result = Map.of();
        for (Map.Entry<String, byte[]> entry : resources.entrySet()) {
            String path = entry.getKey();
            if (!path.endsWith(CORE + "rendertype_text.vsh") && !path.endsWith(CORE + "text.vsh")) {
                continue;
            }
            String directory = path.substring(0, path.indexOf(CORE));
            if (metadata == null ? !directory.isEmpty() && !directory.startsWith("betterhud_") : !targets.contains(directory)) {
                continue;
            }
            Map<Integer, BetterHudShader> layouts = parse(new String(entry.getValue(), StandardCharsets.UTF_8), path, staticGuiScale);
            if (!result.isEmpty() && !result.equals(layouts)) {
                throw new IllegalArgumentException("Conflicting BetterHud shaders at " + path);
            }
            result = layouts;
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("No BetterHud text shader found for " + targets);
        }
        result.forEach((id, shader) -> {
            if (shader.x.scale <= 0 || shader.y.scale <= 0) {
                logger.warn("BetterHud layout " + id + " has a non-positive scale. Only advances will be retained.");
            } else if (staticGuiScale == 1 && (shader.x.screenScale || shader.y.screenScale)) {
                logger.warn("BetterHud layout " + id + " uses static-scale. Set static-gui-scale to match the reference Java GUI scale.");
            } else if (shader.property != 0) {
                logger.warn("BetterHud layout " + id + " uses shader effects. Bedrock will use static UI units.");
            }
        });
        return result;
    }

    private static Map<Integer, BetterHudShader> parse(String shader, String path, int staticGuiScale) {
        Matcher constant = CONSTANT.matcher(shader);
        Map<String, String> constants = new HashMap<>();
        while (constant.find()) {
            if (constants.put(constant.group(1), constant.group(2).strip()) != null) {
                throw new IllegalArgumentException("Duplicate BetterHud shader constant in " + path);
            }
        }
        if (!constants.equals(Map.of(
                "HEIGHT_BIT",
                "13",
                "MAX_BIT",
                "10",
                "ADD_OFFSET",
                "4095"
        ))) {
            throw new IllegalArgumentException("Unknown BetterHud shader encoding in " + path);
        }

        // 只接受 BetterHud 生成的有限赋值序列，不解释 GLSL 表达式。
        String compact = shader.replaceAll("\\s+", "");
        int start = compact.indexOf(SWITCH);
        int end = compact.indexOf('}', start);
        if (start < 0 || end < 0 || start != compact.lastIndexOf(SWITCH)) {
            throw new IllegalArgumentException("Missing or ambiguous BetterHud layout switch in " + path);
        }
        Matcher layout = LAYOUT.matcher(compact).region(start + SWITCH.length(), end);
        Map<Integer, BetterHudShader> result = new HashMap<>();
        while (layout.regionStart() < end) {
            if (!layout.lookingAt()) {
                throw new IllegalArgumentException("Unknown BetterHud layout at " + path + " offset " + layout.regionStart());
            }
            int id = Integer.parseInt(layout.group("id"));
            BetterHudShader value = new BetterHudShader(
                    decimal(layout, "guiX", 0),
                    decimal(layout, "guiY", 0),
                    integer(layout, "layer"),
                    decimal(layout, "opacity", 1),
                    axis(layout, "x", staticGuiScale),
                    axis(layout, "y", staticGuiScale),
                    integer(layout, "property")
            );
            if (id < 1 || id >= 1024 || value.opacity < 0 || value.opacity > 1 || result.put(id, value) != null) {
                throw new IllegalArgumentException("Invalid or duplicate BetterHud layout " + id + " in " + path);
            }
            layout.region(layout.end(), end);
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Empty BetterHud layout switch in " + path);
        }
        return result;
    }

    private static String scale(String axis) {
        return "(?:pos\\." + axis + "=\\(pos\\." + axis + "-\\((?<pivot" + axis + ">-?\\d+)\\)\\)\\*"
                + "(?<scale" + axis + ">" + NUMBER + ")(?<screen" + axis + ">\\*uiScreen\\." + axis + ")?"
                + "\\+\\(\\k<pivot" + axis + ">\\);)?";
    }

    private static Axis axis(Matcher matcher, String name, int staticGuiScale) {
        // Java 的 uiScreen 为逻辑尺寸与屏幕像素之比，只有公式包含它的轴才需要折算。
        boolean screenScale = matcher.group("screen" + name) != null;
        double scale = decimal(matcher, "scale" + name, 1);
        return new Axis(screenScale ? scale / staticGuiScale : scale, integer(matcher, "pivot" + name), screenScale);
    }

    private static int integer(Matcher matcher, String name) {
        String value = matcher.group(name);
        return value == null ? 0 : Integer.parseInt(value);
    }

    private static double decimal(Matcher matcher, String name, double fallback) {
        String value = matcher.group(name);
        double result = value == null ? fallback : Double.parseDouble(value);
        if (!Double.isFinite(result)) {
            throw new IllegalArgumentException("Invalid BetterHud shader value for " + name);
        }
        return result;
    }

    record Axis(double scale, int pivot, boolean screenScale) {

        int position(double value) {
            return Math.toIntExact(Math.round((value - this.pivot) * this.scale + this.pivot));
        }
    }
}
