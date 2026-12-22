package net.momirealms.craftengine.core.pack.bedrock.item.display;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.BedrockDisplayStyle;

import java.util.List;
import java.util.StringJoiner;

final class BedrockDisplayInterpolation {
    private static final List<String> AXES = List.of("x", "y", "z");
    private static final List<String> QUATERNION_AXES = List.of("x", "y", "z", "w");
    private static final List<String> VECTOR_GROUPS = List.of("pos", "size");
    private static final List<String> ROTATION_GROUPS = List.of("left", "right");
    private static final String FRACTION = "t.fraction = !v.ce_active || v.ce_duration <= 0 ? 1 : math.clamp((q.life_time - v.ce_start) / v.ce_duration, 0, 1); ";
    private static final List<String> PRE_ANIMATION = buildPreAnimation();

    private BedrockDisplayInterpolation() {
    }

    static JsonObject scripts(JsonArray animate) {
        JsonObject result = new JsonObject();
        result.add("animate", animate);
        JsonArray initialize = new JsonArray();
        initialize.add("v.ce_style = -1; v.ce_seen = -1; v.ce_start = 0; v.ce_duration = 0; v.ce_active = 0; v.ce_t = -1;");
        result.add("initialize", initialize);
        JsonArray update = new JsonArray(PRE_ANIMATION.size());
        PRE_ANIMATION.forEach(update::add);
        result.add("pre_animation", update);
        return result;
    }

    private static List<String> buildPreAnimation() {
        return List.of(
                "t.ce_style = q.property('" + BedrockDisplayStyle.PROPERTY + "'); "
                        + "t.ce_style != v.ce_style ? {v.ce_style = t.ce_style; "
                        + "v.ce_billboard = math.mod(v.ce_style, " + BedrockDisplayStyle.HIDDEN_FLAG + "); "
                        + "v.ce_hidden = math.mod(v.ce_style, " + BedrockDisplayStyle.VARIANT_STRIDE + ") >= " + BedrockDisplayStyle.HIDDEN_FLAG + "; "
                        + "v.ce_variant = math.floor(v.ce_style / " + BedrockDisplayStyle.VARIANT_STRIDE + "); };",
                "t.seq = q.property('ce:interpolation'); v.ce_seen != t.seq ? {" + updateInterpolation() + "};",
                "v.ce_t < 1 ? {" + FRACTION + "v.ce_t != t.fraction ? {" + sampleTransform(true) + "v.ce_t = t.fraction; }; };"
        );
    }

    private static String updateInterpolation() {
        StringBuilder changed = new StringBuilder("t.flags = math.mod(t.seq, 8); t.snap = v.ce_seen < 0 || t.flags >= 4; ");
        changed.append("t.snap || t.flags > 0 ? {");
        // 换段前只需补采样仍在移动的旧姿态。最终渲染仍逐帧更新进度，便于单独修改时长。
        changed.append("!t.snap && v.ce_t < 1 && (v.ce_pos_moving || v.ce_size_moving || v.ce_left_moving || v.ce_right_moving) ? {")
                .append(FRACTION).append("v.ce_t != t.fraction ? {").append(sampleTransform(false)).append("}; }; ");
        StringBuilder start = new StringBuilder();
        for (String group : List.of("pos", "size", "left", "right")) {
            for (String axis : axes(group)) {
                String name = group + '_' + axis;
                changed.append("v.ce_to_").append(name).append(" = q.property('ce:").append(name).append("'); ");
                start.append("v.ce_from_").append(name).append(" = v.ce_").append(name).append("; ");
            }
        }
        // 瞬移固定采样终点，不依赖旧起点。四元数仍由渲染阶段归一化并刷新欧拉角。
        changed.append("t.snap ? {v.ce_active = 0; ");
        for (String group : VECTOR_GROUPS) {
            changed.append("v.ce_").append(group).append("_moving = 0; ");
            StringJoiner differences = new StringJoiner(" || ");
            for (String axis : AXES) {
                String name = group + '_' + axis;
                changed.append("v.ce_").append(name).append(" = v.ce_to_").append(name).append("; ");
                differences.add("v.ce_from_" + name + " != v.ce_to_" + name);
            }
            start.append("v.ce_").append(group).append("_moving = ").append(differences).append("; ");
        }
        for (String group : ROTATION_GROUPS) {
            String q = "v.ce_" + group + '_';
            changed.append(q).append("moving = 0; ").append(q).append("refresh = 1; ").append(q).append("sign = 1; ");
            start.append(prepareRotation(group));
        }
        changed.append("} : {").append(start);
        changed.append("math.mod(t.flags, 2) == 1 ? {v.ce_start = q.life_time + q.property('ce:delay'); v.ce_active = 1;}; }; }; ");
        changed.append("v.ce_duration = q.property('ce:duration'); v.ce_t = -1; v.ce_seen = t.seq;");
        return changed.toString();
    }

    private static void appendEulerAngles(StringBuilder pose, String q) {
        String x = q + "x";
        String y = q + "y";
        String z = q + "z";
        String w = q + "w";
        pose.append("t.sy = math.clamp(2 * (" + w + " * " + y + " - " + z + " * " + x + "), -1, 1); ");
        pose.append(q).append("ry = math.asin(t.sy); ");
        pose.append("math.abs(t.sy) >= 0.9999999 ? {");
        pose.append(q).append("rx = 0; ").append(q).append("rz = 2 * math.atan2(" + z + ", " + w + "); ");
        pose.append("} : {t.yy = ").append(y).append(" * ").append(y).append("; ");
        pose.append(q).append("rx = math.atan2(2 * (").append(w + " * " + x + " + " + y + " * " + z + "), 1 - 2 * (" + x + " * " + x + " + t.yy)); ");
        pose.append(q).append("rz = math.atan2(2 * (").append(w + " * " + z + " + " + x + " * " + y + "), 1 - 2 * (t.yy + " + z + " * " + z + ")); }; ");
        pose.append(q).append("refresh = 0; ");
    }

    private static List<String> axes(String group) {
        return group.equals("left") || group.equals("right") ? QUATERNION_AXES : AXES;
    }

    private static String prepareRotation(String group) {
        String q = "v.ce_" + group + '_';
        StringJoiner differences = new StringJoiner(" || ");
        StringJoiner dot = new StringJoiner(" + ");
        for (String axis : QUATERNION_AXES) {
            String from = "v.ce_from_" + group + '_' + axis;
            String to = "v.ce_to_" + group + '_' + axis;
            differences.add(from + " != " + to);
            dot.add(from + " * " + to);
        }
        // 旧段转动而新段静止时也要刷新一次。非线性分支的夹角严格大于零，用零表示线性插值。
        return q + "refresh = " + q + "moving; "
                + q + "moving = " + differences + "; "
                + q + "moving || " + q + "refresh ? {"
                + "t.dot = " + dot + "; "
                + q + "sign = t.dot < 0 ? -1 : 1; t.dot = math.clamp(math.abs(t.dot), 0, 1); "
                + q + "angle = t.dot > 0.9995 ? 0 : math.acos(t.dot); "
                + q + "angle > 0 ? {" + q + "sin = math.max(0.000001, math.sin(" + q + "angle)); }; }; ";
    }

    private static String sampleTransform(boolean render) {
        StringBuilder result = new StringBuilder();
        for (String group : VECTOR_GROUPS) {
            result.append("v.ce_").append(group).append("_moving ? {");
            for (String axis : AXES) {
                String name = group + '_' + axis;
                result.append("v.ce_").append(name).append(" = math.lerp(v.ce_from_").append(name).append(", v.ce_to_").append(name).append(", t.fraction); ");
            }
            result.append("}; ");
        }
        for (String group : ROTATION_GROUPS) {
            String q = "v.ce_" + group + '_';
            result.append(q).append("moving");
            if (render) {
                result.append(" || ").append(q).append("refresh");
            }
            result.append(" ? {t.fraction == 0 ? {");
            for (String axis : QUATERNION_AXES) {
                result.append("t.q").append(axis).append(" = v.ce_from_").append(group).append('_').append(axis).append("; ");
            }
            result.append("} : {t.fraction == 1 ? {");
            for (String axis : QUATERNION_AXES) {
                result.append("t.q").append(axis).append(" = v.ce_to_").append(group).append('_').append(axis).append(" * ").append(q).append("sign; ");
            }
            result.append("} : {t.a = 1 - t.fraction; t.b = t.fraction; ");
            result.append(q).append("angle > 0 ? {");
            result.append("t.a = math.sin(t.a * ").append(q).append("angle) / ").append(q).append("sin; ");
            result.append("t.b = math.sin(t.b * ").append(q).append("angle) / ").append(q).append("sin; }; ");
            result.append("t.b = t.b * ").append(q).append("sign; ");
            for (String axis : QUATERNION_AXES) {
                String name = group + '_' + axis;
                result.append("t.q").append(axis).append(" = v.ce_from_").append(name).append(" * t.a + v.ce_to_").append(name).append(" * t.b; ");
            }
            result.append("}; }; ");
            result.append("t.length = math.sqrt(math.max(0.000000000001, t.qx * t.qx + t.qy * t.qy + t.qz * t.qz + t.qw * t.qw)); ");
            for (String axis : QUATERNION_AXES) {
                result.append(q).append(axis).append(" = t.q").append(axis).append(" / t.length; ");
            }
            if (render) {
                appendEulerAngles(result, q);
            }
            result.append("}; ");
        }
        return result.toString();
    }
}
