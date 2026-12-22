package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

import java.util.*;

record DisplayShapeLayout(int[] indices, List<Batch> batches, Collection<IntList> animationGroups) {
    static DisplayShapeLayout build(int count, Map<RenderPage, Map<Integer, Draw>> pages, Int2ObjectMap<JsonObject> animations) {
        Shape[] shapes = new Shape[count];
        for (int i = 0; i < count; i++) {
            JsonObject animation = animations.get(i + 1);
            shapes[i] = new Shape(i + 1, animation == null ? "" : animation.toString());
        }
        // 预留页和跨页复用会改变材质的绘制顺序。按原控制器顺序收集每个形状实际绘制的层。
        for (Map.Entry<RenderPage, Map<Integer, Draw>> entry : pages.entrySet()) {
            if (entry.getValue() != null) {
                entry.getValue().forEach((id, draw) -> shapes[id - 1].add(entry.getKey(), draw));
            }
        }
        Arrays.sort(shapes);
        int[] indices = new int[count + 1];
        Map<RenderPage, Batch> packed = new LinkedHashMap<>();
        Map<String, IntList> groups = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            Shape shape = shapes[i];
            int index = i + 1;
            indices[shape.id] = index;
            if (!shape.animation.isEmpty()) {
                groups.computeIfAbsent(shape.animation, ignored -> new IntArrayList(1)).add(shape.id);
            }
            for (int layer = 0; layer < shape.layers.size(); layer++) {
                Layer value = shape.layers.get(layer);
                RenderPage page = value.page.at(index, layer);
                packed.computeIfAbsent(page, Batch::new).draws.put(index, value.draw);
            }
        }
        List<Batch> ordered = new ArrayList<>(packed.values());
        ordered.sort(Comparator.comparingInt(batch -> batch.page.layer));
        return new DisplayShapeLayout(indices, ordered, groups.values());
    }

    private static final class Shape implements Comparable<Shape> {
        private final int id;
        private final String animation;
        private final List<Layer> layers = new ArrayList<>(1);
        private boolean dyed;
        private boolean animated;

        private Shape(int id, String animation) {
            this.id = id;
            this.animation = animation;
        }

        private void add(RenderPage page, Draw draw) {
            this.layers.add(new Layer(page, draw));
            this.dyed |= page.shade >= 0 || !page.dyeCondition.isEmpty();
            this.animated |= page.interval > 0;
        }

        @Override
        public int compareTo(Shape other) {
            if (this.dyed != other.dyed) {
                return this.dyed ? -1 : 1;
            }
            if (this.animated != other.animated) {
                return this.animated ? -1 : 1;
            }
            int common = Math.min(this.layers.size(), other.layers.size());
            for (int i = 0; i < common; i++) {
                int order = RenderPage.ORDER.compare(this.layers.get(i).page, other.layers.get(i).page);
                if (order != 0) {
                    return order;
                }
            }
            // 相同前缀下多层形状优先，让额外图层尽量落在同一页内。
            int order = Integer.compare(other.layers.size(), this.layers.size());
            return order != 0 ? order : this.animation.compareTo(other.animation);
        }
    }

    record RenderPage(
            int start,
            int layer,
            int frames,
            int interval,
            String dyeCondition,
            int shade
    ) {
        private static final Comparator<RenderPage> ORDER = Comparator.comparing(RenderPage::type)
                .thenComparingInt(RenderPage::frames)
                .thenComparingInt(RenderPage::interval)
                .thenComparingInt(RenderPage::shade)
                .thenComparing(RenderPage::dyeCondition);

        private Pass type() {
            if (this.shade >= 0) {
                return Pass.DYE_MASK;
            }
            if (!this.dyeCondition.isEmpty()) {
                return Pass.DYE_BASE;
            }
            return this.interval > 0 ? Pass.ANIMATED : Pass.STATIC;
        }

        RenderPage at(int shape, int layer) {
            return of(
                    shape,
                    layer,
                    this.frames,
                    this.interval,
                    this.dyeCondition,
                    this.shade
            );
        }

        static RenderPage of(
                int shape,
                int layer,
                int frames,
                int interval,
                String dyeCondition,
                int shade
        ) {
            int pageSize = Math.clamp(256 / frames, 1, 64);
            return new RenderPage(
                    (shape - 1) / pageSize * pageSize + 1,
                    layer,
                    frames,
                    interval,
                    dyeCondition,
                    shade
            );
        }
    }

    private enum Pass {
        DYE_BASE, ANIMATED, DYE_MASK, STATIC
    }

    record Batch(RenderPage page, SequencedMap<Integer, Draw> draws) {
        private Batch(RenderPage page) {
            this(page, new LinkedHashMap<>());
        }
    }

    private record Layer(RenderPage page, Draw draw) {
    }

    record Draw(String geometry, JsonArray frames) {
    }
}
