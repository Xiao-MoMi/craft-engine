package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;

public final class BedrockDisplayPartitions {
    private static final int LIMIT = 512;
    private final List<Page> pages = new ArrayList<>();
    private final JsonArray routes = new JsonArray();
    private int shapeCount;
    private int maxShapes = Integer.MAX_VALUE;

    public void layout(int shapeCount, int maxShapes) {
        if (maxShapes < 1) {
            throw new IllegalArgumentException("maxShapes must be positive");
        }
        this.shapeCount = shapeCount;
        this.maxShapes = maxShapes;
    }

    public void controller(int first, int last) {
        this.pages.add(new Page(this.pages.size(), first, last));
    }

    JsonArray routes() {
        return this.routes;
    }

    List<Part> split(JsonObject source, JsonObject definitions) {
        JsonArray active = source.getAsJsonArray("render_controllers");
        if (this.shapeCount <= this.maxShapes && active.size() <= LIMIT
                && source.getAsJsonObject("textures").size() <= LIMIT
                && source.getAsJsonObject("geometry").size() <= LIMIT) {
            return List.of();
        }
        if (active.size() != this.pages.size() + 1) {
            return List.of();
        }
        // 页按绘制顺序生成，分组只使用排序后的形状区间。末尾的手持控制器属于形状 0。
        this.pages.sort(Comparator.comparingInt(Page::first));
        List<Part> result = new ArrayList<>();
        Group group = new Group(1);
        group.indices.set(active.size() - 1);
        Set<String> names = new LinkedHashSet<>();
        int pending = 0;
        int start = 0;
        while (start < this.pages.size() || this.shapeCount - group.first >= this.maxShapes) {
            int first = start < this.pages.size() ? this.pages.get(start).first() : this.shapeCount;
            boolean full = first - group.first >= this.maxShapes;
            if (full) {
                first = group.first + this.maxShapes;
            }
            int end = start;
            names.clear();
            while (end < this.pages.size() && this.pages.get(end).first() == first) {
                this.pages.get(end++).collect(active, definitions, names);
            }
            if (full || (first > group.first && !group.fits(names, end - start))) {
                result.add(group.build(source, result.size()));
                Group next = new Group(first);
                // 动画页的宽度取决于帧数，可能跨过边界。两侧共用原控制器及其完整帧数组。
                while (pending < start && this.pages.get(pending).last() < first) {
                    pending++;
                }
                for (int i = pending; i < start; i++) {
                    Page page = this.pages.get(i);
                    if (page.last() >= first) {
                        next.indices.set(page.index());
                        page.collect(active, definitions, names);
                    }
                }
                group = next;
            }
            for (int i = start; i < end; i++) {
                group.indices.set(this.pages.get(i).index());
            }
            group.add(names);
            start = end;
        }
        if (result.isEmpty()) {
            return List.of();
        }
        result.add(group.build(source, result.size()));
        for (int i = 1; i < result.size(); i++) {
            Part part = result.get(i);
            JsonArray route = new JsonArray(2);
            route.add(part.first());
            route.add(part.description().get("identifier"));
            this.routes.add(route);
        }
        return result;
    }

    record Part(int first, JsonObject description) {
    }

    private record Page(int index, int first, int last) {
        private void collect(JsonArray active, JsonObject definitions, Set<String> names) {
            String id = active.get(this.index).getAsJsonObject().keySet().iterator().next();
            JsonObject controller = definitions.getAsJsonObject(id);
            BedrockResourceSharing.collectStrings(controller.get("geometry"), names);
            BedrockResourceSharing.collectStrings(controller.get("textures"), names);
            BedrockResourceSharing.collectStrings(controller.get("arrays"), names);
        }
    }

    private static final class Group {
        private final int first;
        private final BitSet indices = new BitSet();
        private final Set<String> textures = new LinkedHashSet<>();
        private final Set<String> geometry = new LinkedHashSet<>();

        private Group(int first) {
            this.first = first;
            this.textures.add("Texture.default");
            this.geometry.add("Geometry.empty");
        }

        private boolean fits(Set<String> names, int count) {
            if (this.indices.cardinality() + count > LIMIT) {
                return false;
            }
            int textures = this.textures.size();
            int geometry = this.geometry.size();
            for (String name : names) {
                if (name.startsWith("Texture.") && !this.textures.contains(name)) {
                    textures++;
                } else if (name.startsWith("Geometry.") && !this.geometry.contains(name)) {
                    geometry++;
                }
            }
            return textures <= LIMIT && geometry <= LIMIT;
        }

        private void add(Set<String> names) {
            for (String name : names) {
                if (name.startsWith("Texture.")) {
                    this.textures.add(name);
                } else if (name.startsWith("Geometry.")) {
                    this.geometry.add(name);
                }
            }
        }

        private Part build(JsonObject source, int index) {
            JsonObject description = new JsonObject();
            source.entrySet().forEach(entry -> description.add(entry.getKey(), entry.getValue()));
            if (index != 0) {
                description.addProperty("identifier", source.get("identifier").getAsString() + "_" + index);
            }
            description.add("geometry", select(source.getAsJsonObject("geometry"), this.geometry));
            description.add("textures", select(source.getAsJsonObject("textures"), this.textures));
            JsonArray active = source.getAsJsonArray("render_controllers");
            JsonArray selected = new JsonArray(this.indices.cardinality());
            for (int i = this.indices.nextSetBit(0); i >= 0; i = this.indices.nextSetBit(i + 1)) {
                selected.add(active.get(i));
            }
            description.add("render_controllers", selected);
            return new Part(this.first, description);
        }

        private static JsonObject select(JsonObject source, Set<String> names) {
            JsonObject selected = new JsonObject();
            for (String name : names) {
                String alias = name.substring(name.indexOf('.') + 1);
                JsonElement target = Objects.requireNonNull(source.get(alias), name);
                selected.add(alias, target);
            }
            return selected;
        }
    }
}
