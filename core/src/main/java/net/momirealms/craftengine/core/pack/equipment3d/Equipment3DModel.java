package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.pack.equipment3d.Equipment3DProfile.Piece;
import net.momirealms.craftengine.core.plugin.locale.TranslationManager;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

public record Equipment3DModel(
        Equipment3DProfile profile,
        boolean grouped,
        List<Texture> textures,
        List<Node> outliner,
        List<Cube> cubes,
        Map<Integer, double[]> pivots,
        double[] headPivot,
        int skippedNonCube
) {
    public static List<Equipment3DModel> read(Path blueprint) throws IOException {
        JsonObject source = GsonHelper.readJsonObjectFromFile(blueprint);
        if (source == null) {
            throw new IllegalArgumentException(TranslationManager.message("resource_pack.equipment3d.invalid_project"));
        }
        return parse(source);
    }

    public static Map<String, Texture> fallbackTextures(List<Equipment3DModel> models) {
        List<Texture> textures = models.getFirst().textures;
        Map<String, Integer> indices = Equipment3DTextures.indexTextures(textures);
        Map<String, Texture> fallbacks = new HashMap<>();
        for (Equipment3DModel model : models) {
            for (Piece piece : model.profile.pieces()) {
                int index = Equipment3DTextures.fallbackIndex(indices, piece.layer());
                if (index >= 0) {
                    fallbacks.put(piece.layer(), textures.get(index));
                }
            }
        }
        return fallbacks;
    }

    static List<Equipment3DModel> parse(JsonObject root) {
        return new Equipment3DModelParser(root).parse();
    }

    public String type() {
        return this.profile.type();
    }

    Baked bake(boolean helmetAsArmor) {
        Baker baker = new Baker(helmetAsArmor, null);
        baker.walk(this.outliner, null, -1, false);
        baker.bounds.values().forEach(Bounds::center);
        return new Baked(baker.faces, baker.headCubes, this.headPivot, baker.headRotatedAncestor);
    }

    boolean hasFallbackFace(Piece piece) {
        Baker baker = new Baker(true, piece);
        baker.walk(this.outliner, null, -1, false);
        if (baker.foundFallbackFace) {
            return true;
        }
        // 未指定旋转中心时，先用完整包围盒计算相对坐标，再检查顶点是否超出贴图编码范围
        baker.bounds.values().forEach(Bounds::center);
        for (double[][] positions : baker.pendingFaces) {
            if (Equipment3DAtlas.hasArea(positions)) {
                return true;
            }
        }
        return false;
    }

    public record Texture(
            int index,
            String name,
            @Nullable String source,
            int uvWidth,
            int uvHeight,
            @Nullable JsonObject mcmeta
    ) {
        public boolean isBase() {
            return Equipment3DTextures.isBase(this.name);
        }
    }

    public sealed interface Node permits Group, Cube {
    }

    public record Group(
            String name,
            int part,
            int taggedPart,
            double[] origin,
            double[] rotation,
            boolean restPose,
            Transform transform,
            List<Node> children
    ) implements Node {
    }

    public record Transform(double[] scale, double[] offset) {
        public static final Transform IDENTITY = new Transform(new double[]{1, 1, 1}, new double[3]);

        double[] point(double[] point) {
            return this.delta(point, this.offset);
        }

        double[] delta(double[] point, double[] reference) {
            return new double[]{
                    (point[0] - reference[0]) / this.scale[0],
                    (point[1] - reference[1]) / this.scale[1],
                    (point[2] - reference[2]) / this.scale[2]
            };
        }
    }

    public record Cube(
            String name,
            double[] from,
            double[] to,
            double[] origin,
            double[] rotation,
            double[] stretch,
            double inflate,
            Map<String, FaceDef> faces
    ) implements Node {
    }

    public record FaceDef(double[] uv, int texture, int rotation) {
        double[][] coordinates(Texture texture) {
            double u1 = this.uv[0] / texture.uvWidth;
            double u2 = this.uv[2] / texture.uvWidth;
            double v1 = 1 - this.uv[1] / texture.uvHeight;
            double v2 = 1 - this.uv[3] / texture.uvHeight;
            // 每转 90 度就将四个 UV 依次移到相邻顶点，保留面的顶点顺序
            int quarterTurns = (Math.floorMod(this.rotation, 360) + 89) / 90;
            double[][] coordinates = new double[4][];
            coordinates[(3 - quarterTurns) & 3] = new double[]{u1, v1};
            coordinates[(2 - quarterTurns) & 3] = new double[]{u2, v1};
            coordinates[(1 - quarterTurns) & 3] = new double[]{u2, v2};
            coordinates[(-quarterTurns) & 3] = new double[]{u1, v2};
            return coordinates;
        }
    }

    record Baked(List<Face> faces, List<Cube> headCubes, double[] headPivot, boolean headRotatedAncestor) {
    }

    record Face(
            int part,
            boolean waist,
            boolean outline,
            int texture,
            double[][] pos,
            double[][] uv
    ) {
    }

    public static boolean nonZero(double[] vector) {
        return Math.abs(vector[0]) > 1e-9 || Math.abs(vector[1]) > 1e-9 || Math.abs(vector[2]) > 1e-9;
    }

    private final class Baker {
        private static final String[] DIRECTIONS = {"north", "east", "south", "west", "up", "down"};
        private static final int[][] WINDING = {
                {3, 6, 4, 1}, {2, 3, 1, 0}, {7, 2, 0, 5},
                {6, 7, 5, 4}, {5, 0, 1, 4}, {6, 3, 2, 7}
        };
        private final boolean humanoid = Equipment3DModel.this.type().equals("humanoid");
        private final boolean baby = Equipment3DModel.this.type().equals("humanoid_baby");
        private final boolean helmetAsArmor;
        @Nullable
        private final Piece previewPiece;
        private final List<double[][]> pendingFaces;
        private final List<Face> faces = new ArrayList<>();
        private final List<Cube> headCubes = new ArrayList<>();
        private final Map<Integer, Bounds> bounds = new HashMap<>();
        private boolean headRotatedAncestor;
        private boolean foundFallbackFace;

        private Baker(boolean helmetAsArmor, @Nullable Piece previewPiece) {
            this.helmetAsArmor = helmetAsArmor;
            this.previewPiece = previewPiece;
            this.pendingFaces = previewPiece == null ? List.of() : new ArrayList<>();
        }

        private void walk(List<Node> nodes, @Nullable Pose parent, int part, boolean rotated) {
            for (Node node : nodes) {
                if (node instanceof Group group) {
                    // 标记为初始姿势的旋转由原版骨骼应用，烘焙时跳过以免重复旋转
                    double[] rotation = group.restPose ? null : rotationMatrix(group.rotation);
                    Pose pose = new Pose(group, rotation, parent);
                    this.walk(group.children, pose, group.part < 0 ? part : group.part, rotated || rotation != null);
                } else if (this.humanoid && part == 1 && !this.helmetAsArmor) {
                    this.headCubes.add((Cube) node);
                    this.headRotatedAncestor |= rotated;
                } else {
                    this.bakeCube((Cube) node, parent, part);
                }
                if (this.foundFallbackFace) {
                    return;
                }
            }
        }

        private void bakeCube(Cube cube, @Nullable Pose parent, int rawPart) {
            // 腰部由躯干骨骼驱动，但幼年模型保留独立的腰部旋转中心
            boolean waist = (this.humanoid || this.baby) && rawPart == 8;
            int part = waist ? 0 : rawPart;
            int pivotPart = this.baby && waist ? 8 : part;
            if (this.previewPiece != null && !Equipment3DLayer.allows(this.previewPiece, part)) {
                return;
            }
            double[] pivot = Equipment3DModel.this.pivots.get(pivotPart);
            boolean outline = this.previewPiece == null && cube.name.toLowerCase(Locale.ROOT).contains("cube_outline");
            double[][] corners = new double[8][];
            double[] matrix = rotationMatrix(cube.rotation);
            for (int i = 0; i < DIRECTIONS.length; i++) {
                FaceDef face = cube.faces.get(DIRECTIONS[i]);
                if (face == null) {
                    continue;
                }
                double[][] positions = new double[4][];
                // 相邻面共用顶点，只用有贴图的面推算缺失的旋转中心
                for (int j = 0; j < 4; j++) {
                    int corner = WINDING[i][j];
                    if (corners[corner] == null) {
                        double[] position = worldCorner(cube, corner, matrix, parent);
                        if (pivot != null) {
                            subtract(position, pivot);
                        } else if (pivotPart >= 0) {
                            this.bounds.computeIfAbsent(pivotPart, ignored -> new Bounds()).add(position);
                        }
                        corners[corner] = position;
                    }
                    positions[j] = corners[corner];
                }
                Texture texture = Equipment3DModel.this.textures.get(face.texture);
                if (this.previewPiece == null) {
                    this.faces.add(new Face(
                            part,
                            waist,
                            outline,
                            face.texture,
                            positions,
                            face.coordinates(texture)
                    ));
                    continue;
                }
                // 腰部和躯干可能共用旋转中心，预览单件装备时也要先统计两者的边界，再筛选面
                if (part == 0 && waist != this.previewPiece.waistBody()) {
                    continue;
                }
                if (texture.source == null || !Equipment3DTextures.isBase(texture.name)) {
                    continue;
                }
                if (pivot == null || !this.pendingFaces.isEmpty()) {
                    this.pendingFaces.add(positions);
                } else if (Equipment3DAtlas.hasArea(positions)) {
                    this.foundFallbackFace = true;
                    return;
                }
            }
        }
    }

    private record Pose(Group group, @Nullable double[] matrix, @Nullable Pose parent) {
    }

    private static double[] worldCorner(Cube cube, int corner, @Nullable double[] matrix, @Nullable Pose parent) {
        double[] point = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            double half = ((cube.to[axis] - cube.from[axis]) / 2 + cube.inflate) * cube.stretch[axis];
            double center = (cube.from[axis] + cube.to[axis]) / 2;
            boolean upper = switch (axis) {
                case 0 -> corner < 4;
                case 1 -> (corner & 2) == 0;
                default -> (corner & 1) == (corner >> 2);
            };
            point[axis] = (upper ? center + half : center - half) - cube.origin[axis];
        }

        // 从立方体到根组逐级应用局部旋转，再撤销模板的预览变换并换算成方块坐标
        rotateAndTranslate(point, matrix, cube.origin, parent);
        for (Pose pose = parent; pose != null; pose = pose.parent) {
            rotateAndTranslate(point, pose.matrix, pose.group.origin, pose.parent);
        }
        Transform transform = parent == null ? Transform.IDENTITY : parent.group.transform;
        for (int axis = 0; axis < 3; axis++) {
            point[axis] = (point[axis] - transform.offset[axis]) / transform.scale[axis] / 16;
        }
        return point;
    }

    @Nullable
    private static double[] rotationMatrix(double[] degrees) {
        if (!nonZero(degrees)) {
            return null;
        }
        double x = degrees[0] * Math.PI / 180;
        double y = degrees[1] * Math.PI / 180;
        double z = degrees[2] * Math.PI / 180;
        double cosX = Math.cos(x);
        double sinX = Math.sin(x);
        double cosY = Math.cos(y);
        double sinY = Math.sin(y);
        double cosZ = Math.cos(z);
        double sinZ = Math.sin(z);
        // 按行存储 Rz × Ry × Rx，顶点依次绕 X、Y、Z 轴旋转
        return new double[]{
                cosY * cosZ, sinX * cosZ * sinY - cosX * sinZ, cosX * cosZ * sinY + sinX * sinZ,
                cosY * sinZ, sinX * sinZ * sinY + cosX * cosZ, cosX * sinZ * sinY - sinX * cosZ,
                -sinY, sinX * cosY, cosX * cosY
        };
    }

    private static void rotateAndTranslate(double[] point, @Nullable double[] matrix, double[] origin, @Nullable Pose parent) {
        double x = point[0];
        double y = point[1];
        double z = point[2];
        for (int i = 0; i < 3; i++) {
            int row = 3 * i;
            if (matrix != null) {
                point[i] = matrix[row] * x + matrix[row + 1] * y + matrix[row + 2] * z;
            }
            point[i] += parent == null ? origin[i] : origin[i] - parent.group.origin[i];
        }
    }

    private static void subtract(double[] point, double[] reference) {
        for (int axis = 0; axis < 3; axis++) {
            point[axis] -= reference[axis];
        }
    }

    private static final class Bounds {
        private final List<double[]> points = new ArrayList<>();
        private final double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};

        private void add(double[] point) {
            this.points.add(point);
            for (int axis = 0; axis < 3; axis++) {
                this.min[axis] = Math.min(this.min[axis], point[axis]);
                this.max[axis] = Math.max(this.max[axis], point[axis]);
            }
        }

        private void center() {
            // 以包围盒底面中心为支点，直接调整各个面共用的顶点坐标
            double[] bottomCenter = {(this.min[0] + this.max[0]) / 2, this.min[1], (this.min[2] + this.max[2]) / 2};
            for (double[] point : this.points) {
                subtract(point, bottomCenter);
            }
        }
    }
}
