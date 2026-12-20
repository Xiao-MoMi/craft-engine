package net.momirealms.craftengine.core.pack.bedrock.model;

import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class JavaPlayerHeadModel {

    private JavaPlayerHeadModel() {
    }

    static JavaModel create(JavaModel base, Key skin, boolean legacyPose) {
        // 26.1 起，原版物品 JSON 自己平移并翻转头颅；此前由特殊模型渲染器完成这一步
        float center = legacyPose ? 8 : 0;
        JavaModel.Rotation rotation = new JavaModel.Rotation(new Vector3f(center, 0, center), legacyPose ? new Vector3f(0, 180, 0) : new Vector3f(0, 0, 180), false);
        JavaModel.Texture texture = new JavaModel.Texture(skin, false, true);
        List<JavaModel.Element> elements = List.of(layer(texture, center, rotation, false), layer(texture, center, rotation, true));
        return new JavaModel(base.id(), JavaModel.GeometryKind.ELEMENTS, Map.of(), elements, base.display(), base.guiLight());
    }

    private static JavaModel.Element layer(JavaModel.Texture texture, float center, JavaModel.Rotation rotation, boolean hat) {
        float padding = hat ? 0.25f : 0;
        float v = hat ? 8 : 0;
        Map<Direction, JavaModel.Face> faces = new EnumMap<>(Direction.class);
        faces.put(Direction.EAST, face(texture, 0, v));
        faces.put(Direction.NORTH, face(texture, 1, v));
        faces.put(Direction.WEST, face(texture, 2, v));
        faces.put(Direction.SOUTH, face(texture, 3, v));
        faces.put(Direction.UP, face(texture, 4, v));
        faces.put(Direction.DOWN, face(texture, 5, v));
        return new JavaModel.Element(new Vector3f(center - 4 - padding, -padding, center - 4 - padding), new Vector3f(center + 4 + padding, 8 + padding, center + 4 + padding), faces, rotation);
    }

    private static JavaModel.Face face(JavaModel.Texture texture, int column, float v) {
        float left = 16f * column / 6;
        float right = 16f * (column + 1) / 6;
        // Geyser 的最后两列是顶面和底面，Java 模型这两个面的 UV 方向相反。
        JavaModel.Uv uv = column >= 4 ? new JavaModel.Uv(right, v + 8, left, v) : new JavaModel.Uv(left, v, right, v + 8);
        return new JavaModel.Face(texture, uv, 0, -1);
    }
}
