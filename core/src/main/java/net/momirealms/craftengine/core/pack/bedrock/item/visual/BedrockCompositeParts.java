package net.momirealms.craftengine.core.pack.bedrock.item.visual;

import com.google.gson.JsonArray;
import net.momirealms.craftengine.core.pack.bedrock.item.visual.BedrockItemDisplayBlocks.GeneratedLayer;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockElementGeometry;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockGeneratedGeometry.EdgeMerging;
import net.momirealms.craftengine.core.pack.bedrock.model.BedrockItemGeometry;
import net.momirealms.craftengine.core.pack.bedrock.texture.JavaPackTextureSource;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BedrockCompositeParts {
    private final LinkedHashMap<List<GeneratedLayer>, Bounds> bounds = new LinkedHashMap<>(64, 0.75f, true);
    private final LinkedHashMap<ScaledPart, Stored> scaled = new LinkedHashMap<>(64, 0.75f, true);

    float fit(List<Piece> pieces, JavaPackTextureSource textures, Map<String, BedrockItemGeometry.Material> images) {
        Bounds group = new Bounds();
        for (Piece piece : pieces) {
            if (piece.layers == null) {
                BedrockElementGeometry.bounds(piece.cubes, group.min, group.max, null);
                continue;
            }
            // 首次展开时测量原始边界。命中时只合并六个极值，等整组缩放确定后再查已写部件。
            Bounds raw = this.bounds.get(piece.layers);
            if (raw == null) {
                piece.expand(textures, images);
                raw = new Bounds();
                BedrockElementGeometry.bounds(piece.cubes, raw.min, raw.max, null);
                remember(this.bounds, piece.layers, raw);
            }
            group.min.min(raw.min);
            group.max.max(raw.max);
        }
        float scale = group.min.x > group.max.x ? 1 : BedrockElementGeometry.fittingScale(group.min, group.max);
        for (Piece piece : pieces) {
            if (piece.layers != null) {
                piece.key = new ScaledPart(piece.layers, scale);
                piece.stored = this.scaled.get(piece.key);
                if (piece.stored != null) {
                    continue;
                }
                if (piece.cubes == null) {
                    piece.expand(textures, images);
                }
            }
            BedrockElementGeometry.scaleCubes(piece.cubes, scale, 8);
        }
        return scale;
    }

    List<BedrockDisplayCubes.Part> store(List<Piece> pieces, BedrockDisplayCubes disk) throws IOException {
        List<BedrockDisplayCubes.Part> parts = new ArrayList<>(pieces.size());
        for (Piece piece : pieces) {
            if (piece.stored != null) {
                parts.add(piece.stored.part);
            } else if (!piece.cubes.isEmpty()) {
                BedrockDisplayCubes.Part part = disk.intern(piece.cubes);
                parts.add(part);
                if (piece.key != null) {
                    remember(this.scaled, piece.key, new Stored(part));
                }
            }
        }
        return parts;
    }

    private static <K, V> void remember(LinkedHashMap<K, V> cache, K key, V value) {
        cache.put(key, value);
        if (cache.size() > 64) {
            cache.pollFirstEntry();
        }
    }

    static final class Piece {
        private final List<GeneratedLayer> layers;
        private JsonArray cubes;
        private ScaledPart key;
        private Stored stored;

        Piece(JsonArray cubes) {
            this.layers = null;
            this.cubes = cubes;
        }

        Piece(List<GeneratedLayer> layers) {
            this.layers = layers;
        }

        private void expand(JavaPackTextureSource textures, Map<String, BedrockItemGeometry.Material> images) {
            this.cubes = new JsonArray();
            for (int i = 0; i < this.layers.size(); i++) {
                GeneratedLayer layer = this.layers.get(i);
                textures.addGeneratedLayer(this.cubes, images.get(layer.material()).data(), layer.material(), i, layer.size(), layer.size(), EdgeMerging.NONE);
            }
        }

        void shelfBounds(Vector3f min, Vector3f max, Matrix4fc matrix, BedrockDisplayCubes disk) throws IOException {
            if (this.stored == null) {
                BedrockElementGeometry.bounds(this.cubes, min, max, matrix);
                return;
            }
            // 旋转后须投影实际顶点。仅记住最近一次相同置物架矩阵的投影，不保留立方体树。
            if (!matrix.equals(this.stored.matrix)) {
                Bounds projected = new Bounds();
                BedrockElementGeometry.bounds(disk.readPart(this.stored.part), projected.min, projected.max, matrix);
                this.stored.projected = projected;
                this.stored.matrix = new Matrix4f(matrix);
            }
            min.min(this.stored.projected.min);
            max.max(this.stored.projected.max);
        }
    }

    private static final class Bounds {
        private final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        private final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
    }

    private record ScaledPart(List<GeneratedLayer> layers, float scale) {
    }

    private static final class Stored {
        private final BedrockDisplayCubes.Part part;
        private Matrix4f matrix;
        private Bounds projected;

        private Stored(BedrockDisplayCubes.Part part) {
            this.part = part;
        }
    }
}
