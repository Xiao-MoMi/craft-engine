package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.Batch;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.Draw;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.RenderPage;
import net.momirealms.craftengine.core.util.ResourcePackUtils;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class DisplayControllers {
    static final String SHAPE_VARIABLE = "v.ce_shape";
    static final String VISIBLE_SHAPE = "v.ce_visible_shape";
    static final String DYED_SHAPE = "v.ce_dye_shape";
    private static final double DYE_BRIGHTNESS = 0.72;
    private static final int HEAVY_THRESHOLD = 64;
    private static final int MAX_SHADE_RUNS = 4;
    private static final int MAX_FRAMES = 256;

    private DisplayControllers() {
    }

    static void write(List<Batch> batches, JsonObject definitions, JsonArray active, JsonArray preAnimation) {
        List<Pass> passes = new ArrayList<>(batches.size());
        for (int i = 0; i < batches.size();) {
            Batch batch = batches.get(i++);
            if (i < batches.size() && canPair(batch, batches.get(i))) {
                passes.add(new Pass(batch.page(), batch.draws(), batches.get(i++), null));
                continue;
            }
            if (batches.size() > HEAVY_THRESHOLD && batch.page().shade() >= 0) {
                int end = i;
                while (end < batches.size() && sameMaskSlot(batch.page(), batches.get(end).page())) {
                    end++;
                }
                if (end > i) {
                    addMasks(passes, batches.subList(i - 1, end));
                    i = end;
                    continue;
                }
            }
            passes.add(new Pass(batch));
        }
        Map<String, String> variables = cacheDyeConditions(passes, preAnimation);
        for (Pass pass : passes) {
            String id = "controller.render.item_display.p" + definitions.size();
            String variable = pass.page.shade() < 0 ? "" : variables.getOrDefault(pass.page.dyeCondition(), "");
            pass.write(id, definitions, active, false, variable);
        }
    }

    private static Map<String, String> cacheDyeConditions(List<Pass> passes, JsonArray preAnimation) {
        Map<String, String> variables = new HashMap<>();
        int count = 0;
        for (Pass pass : passes) {
            String condition = pass.page.dyeCondition();
            if (pass.page.shade() < 0 || condition.isEmpty()) {
                continue;
            }
            // 只为重复的遮罩条件生成变量。每帧重新赋值，隐藏、撤销染色或切到预烘焙色时均不命中。
            if ("".equals(variables.putIfAbsent(condition, ""))) {
                String variable = "v.ce_dynamic_shape_" + count++;
                variables.put(condition, variable);
                preAnimation.add(variable + " = (" + DYED_SHAPE + " > 0 && (" + condition + ")) ? " + DYED_SHAPE + " : -1;");
            }
        }
        return variables;
    }

    private static boolean canPair(Batch base, Batch baked) {
        RenderPage first = base.page();
        RenderPage second = baked.page();
        if (first.shade() >= 0 || second.shade() >= 0 || first.interval() != 0 || second.interval() != 0
                || first.frames() != 1 || second.frames() != 1 || second.dyeCondition().isEmpty()
                || !first.dyeCondition().equals("!(" + second.dyeCondition() + ")")) {
            return false;
        }
        SequencedSet<Integer> shapes = base.draws().sequencedKeySet();
        if (shapes.size() != baked.draws().size() || shapes.getLast() - shapes.getFirst() + 1 > MAX_FRAMES / 2) {
            return false;
        }
        for (Map.Entry<Integer, Draw> entry : base.draws().entrySet()) {
            Draw other = baked.draws().get(entry.getKey());
            if (other == null || !other.geometry().equals(entry.getValue().geometry())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameMaskSlot(RenderPage first, RenderPage second) {
        return second.shade() >= 0 && second.layer() == first.layer() && second.frames() == first.frames()
                && second.interval() == first.interval() && second.dyeCondition().equals(first.dyeCondition());
    }

    private static void addMasks(List<Pass> passes, List<Batch> group) {
        // 同一绘制序号的每个形状只有一个材质。按全局形状号重排这个序号，不跨越其他层。
        Map<Integer, TintedDraw> ordered = new TreeMap<>();
        for (Batch batch : group) {
            for (Map.Entry<Integer, Draw> entry : batch.draws().entrySet()) {
                if (ordered.put(entry.getKey(), new TintedDraw(entry.getValue(), batch.page().shade())) != null) {
                    group.forEach(original -> passes.add(new Pass(original)));
                    return;
                }
            }
        }
        int start = passes.size();
        RenderPage page = group.getFirst().page();
        int width = Math.clamp(MAX_FRAMES / page.frames(), 1, 64);
        int[] colors = new int[MAX_SHADE_RUNS];
        int[] ends = new int[MAX_SHADE_RUNS];
        int runs = 0;
        SequencedMap<Integer, Draw> draws = new LinkedHashMap<>();
        for (Map.Entry<Integer, TintedDraw> entry : ordered.entrySet()) {
            int shape = entry.getKey();
            int color = entry.getValue().shade();
            if (runs > 0 && (shape - draws.sequencedKeySet().getFirst() >= width
                    || (runs == MAX_SHADE_RUNS && color != colors[runs - 1]))) {
                passes.add(new Pass(page, draws, null, overlay(colors, ends, runs)));
                draws = new LinkedHashMap<>();
                runs = 0;
            }
            if (runs == 0 || colors[runs - 1] != color) {
                colors[runs++] = color;
            }
            ends[runs - 1] = shape;
            draws.put(shape, entry.getValue().draw());
        }
        passes.add(new Pass(page, draws, null, overlay(colors, ends, runs)));
        if (passes.size() - start >= group.size()) {
            passes.subList(start, passes.size()).clear();
            group.forEach(original -> passes.add(new Pass(original)));
        }
    }

    private record TintedDraw(Draw draw, int shade) {
    }

    private static JsonObject overlay(int[] colors, int[] ends, int runs) {
        return displayColor(channel(colors, ends, runs, 16), channel(colors, ends, runs, 8), channel(colors, ends, runs, 0));
    }

    private static String channel(int[] colors, int[] ends, int runs, int shift) {
        int previous = colors[runs - 1] >> shift & 255;
        String value = Integer.toString(previous);
        for (int i = runs - 2; i >= 0; i--) {
            int current = colors[i] >> shift & 255;
            if (current != previous) {
                value = "(" + SHAPE_VARIABLE + " <= " + ends[i] + " ? " + current + " : " + value + ")";
                previous = current;
            }
        }
        return value;
    }

    private static JsonObject displayColor(String red, String green, String blue) {
        JsonObject color = new JsonObject();
        // 基岩叠色比预染贴图亮，沿用实测亮度补偿。
        color.addProperty("r", "v.ce_red * " + red + " / 255 * " + DYE_BRIGHTNESS);
        color.addProperty("g", "v.ce_green * " + green + " / 255 * " + DYE_BRIGHTNESS);
        color.addProperty("b", "v.ce_blue * " + blue + " / 255 * " + DYE_BRIGHTNESS);
        color.addProperty("a", 1);
        return color;
    }

    static void writeController(
            RenderPage page,
            SequencedMap<Integer, Draw> draws,
            String id,
            JsonObject controllers,
            JsonArray active,
            boolean head
    ) {
        new Pass(page, draws, null, null).write(id, controllers, active, head, "");
    }

    static void collectReferences(Batch batch, Map<String, String> aliases, Set<String> names) {
        SequencedMap<Integer, Draw> draws = batch.draws();
        Slots slots = Slots.of(draws.sequencedKeySet(), batch.page().frames());
        Draw fallback = draws.lastEntry().getValue();
        // 空槽沿用末尾形状，按与写入数组相同的顺序收集别名，保持分片内资源顺序稳定。
        for (int i = 0; i < slots.size(); i++) {
            Draw draw = draws.getOrDefault(slots.shape(i), fallback);
            String geometry = "Geometry." + draw.geometry();
            names.add(aliases.getOrDefault(geometry, geometry));
            for (JsonElement frame : draw.frames()) {
                String texture = frame.getAsString();
                names.add(aliases.getOrDefault(texture, texture));
            }
        }
    }

    private record Slots(int first, int last, int gapEnd, int gapSize) {
        private static Slots of(SequencedSet<Integer> shapes, int frames) {
            int first = shapes.getFirst();
            int last = shapes.getLast();
            int gapEnd = first;
            int gapSize = 0;
            if (last - first + 1 > shapes.size()) {
                int previous = first;
                for (int shape : shapes) {
                    int skipped = shape - previous - 1;
                    if (skipped > gapSize) {
                        gapSize = skipped;
                        gapEnd = shape;
                    }
                    previous = shape;
                }
            }
            // 稀疏页只折叠最大的空段；可见性条件已排除空槽，至多增加一次索引修正。
            return new Slots(first, last, gapEnd, gapSize * (frames + 1) >= 8 ? gapSize : 0);
        }

        private int size() {
            return this.last - this.first + 1 - this.gapSize;
        }

        private int shape(int slot) {
            int shape = this.first + slot;
            return shape >= this.gapEnd - this.gapSize ? shape + this.gapSize : shape;
        }

        private String expression() {
            return "(" + SHAPE_VARIABLE + " - " + this.first + (this.gapSize > 0 ? " - (" + SHAPE_VARIABLE + " >= " + this.gapEnd + " ? " + this.gapSize + " : 0)" : "") + ")";
        }
    }

    private record Pass(RenderPage page, SequencedMap<Integer, Draw> draws, @Nullable Batch baked, @Nullable JsonObject overlay) {
        private Pass(Batch batch) {
            this(batch.page(), batch.draws(), null, null);
        }

        private void write(String id, JsonObject controllers, JsonArray active, boolean head, String cached) {
            SequencedSet<Integer> shapes = this.draws.sequencedKeySet();
            int first = shapes.getFirst();
            int last = shapes.getLast();
            Draw fallback = this.draws.get(last);
            Draw alternate = this.baked == null ? null : this.baked.draws().get(last);
            Slots slots = Slots.of(shapes, this.page.frames());
            JsonArray meshes = new JsonArray(slots.size());
            int frames = this.baked == null ? this.page.frames() : 2;
            JsonArray textures = head ? null : new JsonArray(slots.size() * frames);
            for (int slot = 0; slot < slots.size(); slot++) {
                int i = slots.shape(slot);
                Draw draw = this.draws.getOrDefault(i, fallback);
                meshes.add("Geometry." + draw.geometry());
                if (!head) {
                    textures.addAll(draw.frames());
                    if (this.baked != null) {
                        Draw other = this.baked.draws().getOrDefault(i, alternate);
                        textures.addAll(other.frames());
                    }
                }
            }
            String index = slots.expression();
            JsonObject controller = new JsonObject();
            controller.addProperty("geometry", ResourcePackUtils.selectBedrockResource(controller, "geometries", "array.meshes", meshes, index));
            JsonArray materials = new JsonArray();
            materials.add(createObject("*", new JsonPrimitive("Material.default")));
            controller.add("materials", materials);
            if (this.page.shade() >= 0) {
                int shade = this.page.shade();
                controller.add("overlay_color", this.overlay != null ? this.overlay
                        : displayColor(Integer.toString(shade >> 16), Integer.toString(shade >> 8 & 255), Integer.toString(shade & 255)));
            }
            if (!head) {
                String sample = index;
                if (this.baked != null) {
                    sample += " * 2 + (" + this.baked.page().dyeCondition() + " ? 1 : 0)";
                } else if (this.page.interval() != 0) {
                    sample += " * " + frames + " + math.mod(math.floor(query.life_time * 20 / " + this.page.interval() + "), " + frames + ")";
                }
                JsonArray selected = new JsonArray();
                selected.add(ResourcePackUtils.selectBedrockResource(controller, "textures", "array.frames", textures, sample));
                controller.add("textures", selected);
            }
            controllers.add(id, controller);
            String variable = this.page.shade() >= 0 ? DYED_SHAPE : VISIBLE_SHAPE;
            String condition = shapeCondition(cached.isEmpty() ? variable : cached, first, last, this.draws);
            if (cached.isEmpty() && this.baked == null && !this.page.dyeCondition().isEmpty()) {
                condition += " && (" + this.page.dyeCondition() + ")";
            }
            active.add(createObject(id, new JsonPrimitive(condition)));
        }
    }

    private static String shapeCondition(String variable, int first, int last, Map<Integer, Draw> draws) {
        if (last - first + 1 == draws.size()) {
            return "(" + shapeRange(variable, first, last, true) + ")";
        }
        StringJoiner present = new StringJoiner(" || ", "(", ")");
        StringJoiner exceptGaps = new StringJoiner(" && ", "(", ")");
        exceptGaps.add(shapeRange(variable, first, last, true));
        // 同一页可以列出有绘制的区间，也可以在页边界内排除空洞。两种条件选较短的一个。
        for (int start = first; start <= last;) {
            boolean included = draws.containsKey(start);
            int end = start;
            while (end < last && draws.containsKey(end + 1) == included) {
                end++;
            }
            (included ? present : exceptGaps).add(shapeRange(variable, start, end, included));
            start = end + 1;
        }
        return present.length() <= exceptGaps.length() ? present.toString() : exceptGaps.toString();
    }

    static String shapeRange(String variable, int first, int last, boolean included) {
        if (first == last) {
            return variable + (included ? " == " : " != ") + first;
        }
        if (included) {
            return variable + " >= " + first + " && " + variable + " <= " + last;
        }
        return "(" + variable + " < " + first + " || " + variable + " > " + last + ")";
    }
}
