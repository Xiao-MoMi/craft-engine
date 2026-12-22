package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.Batch;
import net.momirealms.craftengine.core.pack.bedrock.item.display.DisplayShapeLayout.Draw;
import net.momirealms.craftengine.core.pack.bedrock.output.BedrockDisplayPartitions;

import java.util.*;

import static net.momirealms.craftengine.core.util.GsonHelper.createObject;

final class DisplayControllerPlan implements BedrockDisplayPartitions.Renderer {
    private static final String HELD = "controller.render.item_display.held";
    private final List<Batch> batches;
    private final BitSet transformed = new BitSet();

    DisplayControllerPlan(JsonArray appearances, List<Batch> batches) {
        this.batches = batches;
        // 同一形状的任意展示上下文都可能带有非默认变换。
        for (int i = 1; i < appearances.size(); i++) {
            JsonArray pose = appearances.get(i).getAsJsonArray();
            if (pose.size() > 1 && (!uniform(pose.get(1).getAsJsonArray(), 0) || !uniform(pose.get(3).getAsJsonArray(), 1))) {
                this.transformed.set(pose.get(0).getAsInt());
            }
        }
    }

    private static boolean uniform(JsonArray vector, int value) {
        return vector.get(0).getAsFloat() == value && vector.get(1).getAsFloat() == value && vector.get(2).getAsFloat() == value;
    }

    @Override
    public void collect(int index, Map<String, String> aliases, Set<String> names) {
        DisplayControllers.collectReferences(this.batches.get(index), aliases, names);
    }

    @Override
    public boolean render(List<BedrockDisplayPartitions.Part> parts, JsonObject controllers, Map<String, String> aliases) {
        // 资源共享完成后才知道最终别名和分片边界，跨片控制器只输出各片实际引用的形状与帧。
        JsonObject held = new JsonObject();
        held.addProperty("geometry", "Geometry.empty");
        JsonArray materials = new JsonArray();
        materials.add(createObject("*", new JsonPrimitive("Material.default")));
        held.add("materials", materials);
        JsonArray textures = new JsonArray();
        textures.add("Texture.default");
        held.add("textures", textures);
        controllers.add(HELD, held);
        boolean neutral = false;
        for (int i = 0; i < parts.size(); i++) {
            BedrockDisplayPartitions.Part part = parts.get(i);
            int end = i + 1 < parts.size() ? parts.get(i + 1).first() : Integer.MAX_VALUE;
            JsonObject description = part.description();
            Slice slice = new Slice(part.first(), end, aliases);
            BitSet indices = part.indices();
            for (int index = indices.nextSetBit(0); index >= 0; index = indices.nextSetBit(index + 1)) {
                slice.add(this.batches.get(index));
            }
            slice.write(description, controllers);
            int next = this.transformed.nextSetBit(i == 0 ? 0 : part.first());
            if (next < 0 || next >= end) {
                JsonObject animations = new JsonObject();
                animations.asMap().putAll(description.getAsJsonObject("animations").asMap());
                animations.addProperty("pose", "animation.item_display.pose_neutral");
                description.add("animations", animations);
                neutral = true;
            }
        }
        return neutral;
    }

    private static final class Slice {
        private final int first;
        private final int end;
        private final Map<String, String> aliases;
        private final List<Batch> batches = new ArrayList<>();
        private final Set<String> geometry = new HashSet<>();
        private final Set<String> textures = new HashSet<>();
        private boolean masks;

        private Slice(int first, int end, Map<String, String> aliases) {
            this.first = first;
            this.end = end;
            this.aliases = aliases;
            this.geometry.add("empty");
            this.textures.add("Texture.default");
        }

        private void add(Batch batch) {
            SequencedMap<Integer, Draw> draws = new LinkedHashMap<>();
            for (Map.Entry<Integer, Draw> entry : batch.draws().entrySet()) {
                int shape = entry.getKey();
                if (shape >= this.end) {
                    break;
                }
                if (shape >= this.first) {
                    draws.put(entry.getKey(), this.canonical(entry.getValue()));
                }
            }
            if (!draws.isEmpty()) {
                this.masks |= batch.page().shade() >= 0;
                this.batches.add(new Batch(batch.page(), draws));
            }
        }

        private Draw canonical(Draw draw) {
            String target = this.aliases.get("Geometry." + draw.geometry());
            String geometry = target == null ? draw.geometry() : target.substring("Geometry.".length());
            this.geometry.add(geometry);
            JsonArray frames = draw.frames();
            for (int i = 0; i < frames.size(); i++) {
                String frame = frames.get(i).getAsString();
                String name = this.aliases.getOrDefault(frame, frame);
                this.textures.add(name);
                if (!name.equals(frame)) {
                    if (frames == draw.frames()) {
                        frames = frames.deepCopy();
                    }
                    frames.set(i, new JsonPrimitive(name));
                }
            }
            return target == null && frames == draw.frames() ? draw : new Draw(geometry, frames);
        }

        private void write(JsonObject description, JsonObject controllers) {
            description.getAsJsonObject("geometry").keySet().retainAll(this.geometry);
            description.getAsJsonObject("textures").keySet().removeIf(name -> !this.textures.contains("Texture." + name));
            JsonArray animate = description.getAsJsonObject("scripts").getAsJsonArray("animate");
            JsonObject scripts = BedrockDisplayAssets.displayScripts(animate, this.masks);
            JsonArray active = new JsonArray(this.batches.size() + 1);
            DisplayControllers.write(this.batches, controllers, active, scripts.getAsJsonArray("pre_animation"));
            if (this.first == 1) {
                active.add(createObject(HELD, new JsonPrimitive(DisplayControllers.VISIBLE_SHAPE + " == 0")));
            }
            description.add("render_controllers", active);
            description.add("scripts", scripts);
        }
    }
}
