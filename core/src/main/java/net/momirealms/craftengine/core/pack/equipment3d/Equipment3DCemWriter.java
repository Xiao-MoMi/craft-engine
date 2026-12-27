package net.momirealms.craftengine.core.pack.equipment3d;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.core.util.GsonHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.momirealms.craftengine.core.pack.equipment3d.Equipment3DModelJson.*;

final class Equipment3DCemWriter {
    private static final double[] BODY_ORIGIN = {0, 24, 0};
    private static final String[] HUMANOID = {"body", "head", "right_arm", "left_arm", "right_leg", "left_leg", "right_leg", "left_leg", "body"};
    private static final String[] EQUINE = {"body", "neck", "tail", "front_right_leg", "front_left_leg", "back_right_leg", "back_left_leg", "left_rein", "right_rein"};
    private static final String[] CAMEL = {"body", "head", "tail", "front_right_leg", "front_left_leg", "back_right_leg", "back_left_leg", "right_ear", "left_ear", "reins"};
    private static final String[] HORSE_HEAD = {"head", "mane", "mouth", "left_ear", "right_ear"};
    private static final String[] HORSE_TACK = {"saddle", "headpiece", "noseband", "right_bit", "left_bit"};
    private static final String[] CAMEL_TACK = {"hump", "saddle", "bridle"};
    private static final String[] STRIDER_HAIR = {"hair_right_top", "hair_right_middle", "hair_right_bottom", "hair_left_top", "hair_left_middle", "hair_left_bottom"};
    private final Path directory;
    private final Variants variants;
    private final Equipment3DTextures textures;
    private final Equipment3DCemSkin skin;
    private final String[] names;
    private final Equipment3DModel.Group[] groups;
    private final boolean playerRig;
    private final boolean baby;

    private Equipment3DCemWriter(Variants variants, Path root, Equipment3DModel model, Equipment3DTextures textures, Equipment3DCemSkin skin) {
        this.directory = root.resolve(Equipment3DCemSkin.CEM_DIRECTORY);
        this.variants = variants;
        this.textures = textures;
        this.skin = skin;
        this.playerRig = model.type().equals("humanoid");
        this.baby = model.type().equals("humanoid_baby");
        this.names = switch (model.type()) {
            case "humanoid", "humanoid_baby" -> HUMANOID;
            case "wings" -> new String[]{"right_wing", "left_wing"};
            case "wolf" -> new String[]{"body", "head", "mane", "tail", "leg3", "leg4", "leg1", "leg2"};
            case "horse" -> new String[]{"body", "neck", "tail", "front_right_leg", "front_left_leg", "back_right_leg", "back_left_leg"};
            case "llama" -> new String[]{"body", "head", "leg3", "leg4", "leg1", "leg2", "chest_right", "chest_left"};
            case "pig_saddle" -> new String[]{"body", "head", "leg3", "leg4", "leg1", "leg2"};
            case "strider_saddle" -> new String[]{"body", "right_leg", "left_leg"};
            case "camel_saddle", "camel_husk_saddle" -> CAMEL;
            case "horse_saddle", "donkey_saddle", "mule_saddle", "skeleton_horse_saddle", "zombie_horse_saddle" -> EQUINE;
            case "nautilus_saddle", "nautilus" -> new String[]{"body", "lower_mouth", "upper_mouth", "inner_mouth", "shell"};
            case "happy_ghast" -> new String[]{"body", "goggles"};
            default -> throw new IllegalArgumentException("Unknown EMF equipment type " + model.type());
        };
        this.groups = new Equipment3DModel.Group[this.names.length];
        this.collectParts(model.outliner(), false);
    }

    static void write(
            Variants variants,
            Path root,
            Equipment3DModel model,
            Key modelId,
            Equipment3DTextures textures,
            Map<String, Key> assets,
            Map<String, Integer> layerCounts
    ) throws IOException {
        if (layerCounts.isEmpty()) {
            return;
        }
        Equipment3DCemSkin skin = Equipment3DCemSkin.write(variants.pack, root, model, modelId, textures);
        if (skin == null) {
            return;
        }
        Equipment3DCemWriter writer = new Equipment3DCemWriter(variants, root, model, textures, skin);
        for (Map.Entry<String, Integer> entry : layerCounts.entrySet()) {
            String piece = entry.getKey();
            writer.writePiece(piece, assets.get(piece), entry.getValue());
        }
    }

    private void collectParts(List<Equipment3DModel.Node> nodes, boolean rotatedAncestor) {
        for (Equipment3DModel.Node node : nodes) {
            if (!(node instanceof Equipment3DModel.Group group)) {
                continue;
            }
            int part = group.part();
            if (part < 0 || part >= this.groups.length) {
                this.collectParts(group.children(), rotatedAncestor || Equipment3DModel.nonZero(group.rotation()));
                continue;
            }
            if (rotatedAncestor) {
                this.textures.warn("resource_pack.equipment3d.emf.parent_rotation", group.name());
            }
            if (this.groups[part] != null) {
                this.textures.warn("resource_pack.equipment3d.emf.duplicate_group", this.names[part]);
            } else {
                this.groups[part] = group;
            }
        }
    }

    private static boolean includes(String piece, int part) {
        return switch (piece) {
            case "helmet" -> part == 1;
            case "chestplate" -> part == 0 || part == 2 || part == 3;
            case "leggings" -> part == 4 || part == 5 || part == 8;
            case "boots" -> part == 6 || part == 7;
            default -> true;
        };
    }

    private void writePiece(String piece, Key asset, int layerCount) throws IOException {
        JsonArray models = new JsonArray();
        for (int i = 0; i < this.groups.length; i++) {
            if (this.groups[i] != null && includes(piece, i)) {
                models.add(this.compilePart(i));
            }
        }
        if (models.isEmpty()) {
            this.textures.warn("resource_pack.equipment3d.emf.missing_group", piece);
            return;
        }
        String file = this.baby ? piece + "_baby" : (piece.equals("wings") ? "elytra" : piece);
        this.writeVariant(file, piece, asset, layerCount, models);
        if (piece.equals("llama_decor")) {
            this.writeVariant("trader_llama_decor", piece, asset, layerCount, models);
        } else if (piece.equals("nautilus_saddle")) {
            this.writeVariant("zombie_nautilus_saddle", piece, asset, layerCount, models);
        }
    }

    private void writeVariant(String file, String piece, Key asset, int layerCount, JsonArray models) throws IOException {
        String slot = Equipment3DPackGenerator.slot(piece).name().toLowerCase(Locale.ROOT);
        int variant = this.variants.selectVariant(this.directory, file, slot, asset);
        models.get(0).getAsJsonObject().add("animations", latchAnimations(file, layerCount, models));
        JsonObject jem = new JsonObject();
        JsonArray parts = new JsonArray();
        if (this.playerRig) {
            jem.addProperty("credit", "Armor bindings adapted from Fresh Animations: Player Extension by FreshLX");
            parts.addAll(PlayerRig.MODELS);
        } else {
            jem.addProperty("credit", "Generated by CraftEngine for Entity Model Features");
        }
        parts.addAll(models);
        this.replaceVanillaParts(piece, parts);
        jem.add("models", parts);
        jem.addProperty("texture", this.skin.name());
        jem.add("textureSize", GsonHelper.createArray(this.skin.width(), this.skin.height()));
        GsonHelper.writeGeneratedJsonFile(jem, this.directory.resolve(file + variant + ".jem"));
    }

    private void replaceVanillaParts(String piece, JsonArray parts) {
        // A mapped child keeps its vanilla cubes even when EMF replaces its parent with a custom subtree.
        for (int i = 0; i < this.groups.length; i++) {
            if (this.groups[i] != null || !includes(piece, i)) {
                continue;
            }
            // Only the shell is mapped for nautilus saddles. Replacing the parent would also hide custom mouths.
            if (i == 0 && piece.equals("nautilus_saddle") && (this.groups[1] != null || this.groups[2] != null || this.groups[3] != null)) {
                continue;
            }
            replaceVanillaPart(parts, this.names[i]);
        }
        switch (piece) {
            case "horse_armor" -> replaceVanillaParts(parts, HORSE_HEAD);
            case "horse_saddle", "donkey_saddle", "mule_saddle", "skeleton_horse_saddle", "zombie_horse_saddle" -> {
                replaceVanillaParts(parts, HORSE_HEAD);
                replaceVanillaParts(parts, HORSE_TACK);
            }
            case "camel_saddle", "camel_husk_saddle" -> replaceVanillaParts(parts, CAMEL_TACK);
            case "strider_saddle" -> replaceVanillaParts(parts, STRIDER_HAIR);
        }
    }

    private static void replaceVanillaParts(JsonArray parts, String[] names) {
        for (String name : names) {
            replaceVanillaPart(parts, name);
        }
    }

    private static void replaceVanillaPart(JsonArray parts, String name) {
        JsonObject part = new JsonObject();
        part.addProperty("part", name);
        part.addProperty("id", "equipment3d_empty_" + name);
        part.addProperty("attach", false);
        part.add("boxes", new JsonArray());
        parts.add(part);
    }

    static final class Variants {
        private final Path pack;
        private final Path baseDirectory;
        private final Map<Path, Rules> files = new HashMap<>();

        Variants(Path pack) {
            this.pack = pack;
            this.baseDirectory = pack.resolve(Equipment3DCemSkin.CEM_DIRECTORY);
        }

        private int selectVariant(Path directory, String file, String slot, Key asset) throws IOException {
            String name = file + ".properties";
            Path properties = directory.resolve(name);
            Rules rules = this.files.get(properties);
            if (rules == null) {
                rules = new Rules(properties, this.baseDirectory.resolve(name));
                this.files.put(properties, rules);
            }
            // Match the entire asset ID so the _2d fallback cannot activate this model.
            String match = "raw:iregex:.*(?<![a-z0-9_./-])" + asset.asString().replace(".", "[.]") + "(?![a-z0-9_./-]).*";
            String ownRule = rules.matches.get(match);
            if (ownRule != null) {
                Integer previous = rules.models.get(Integer.parseInt(ownRule));
                if (previous != null) {
                    return previous;
                }
            }
            int number = rules.nextModel;
            while (Files.exists(directory.resolve(file + number + ".jem")) || Files.exists(this.baseDirectory.resolve(file + number + ".jem"))) {
                number++;
            }
            String rule = Integer.toString(rules.nextRule);
            String addition = rules.prefix + "models." + rule + "=" + number + "\n"
                    + "nbt." + rule + ".equipment." + slot + "=" + match + "\n";
            Files.writeString(properties, addition, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            rules.prefix = "";
            rules.matches.put(match, rule);
            rules.models.put(rules.nextRule, number);
            rules.nextRule++;
            rules.nextModel = number + 1;
            return number;
        }
    }

    private static final class Rules {
        private static final Pattern MODEL_RULE = Pattern.compile("models\\.(\\d+)\\s*=\\s*(\\d+)");
        private static final Pattern NBT_RULE = Pattern.compile("nbt\\.(\\d+)\\..*");
        private final Map<Integer, Integer> models = new HashMap<>();
        private final Map<String, String> matches = new HashMap<>();
        private int nextRule = 1;
        private int nextModel = 2;
        private String prefix;

        private Rules(Path properties, Path baseProperties) throws IOException {
            // Inherit the root file only when the first new rule creates an overlay.
            boolean present = Files.exists(properties);
            String existing = present ? Files.readString(properties) : (Files.exists(baseProperties) ? Files.readString(baseProperties) : "");
            this.prefix = present ? "" : existing;
            if (!existing.isEmpty() && !existing.endsWith("\n")) {
                this.prefix += "\n";
            }
            for (String line : existing.split("\\R")) {
                Matcher model = MODEL_RULE.matcher(line.trim());
                if (model.matches()) {
                    int rule = Integer.parseInt(model.group(1));
                    int number = Integer.parseInt(model.group(2));
                    this.models.put(rule, number);
                    this.nextRule = Math.max(this.nextRule, rule + 1);
                    this.nextModel = Math.max(this.nextModel, number + 1);
                    continue;
                }
                int equals = line.indexOf('=');
                if (equals >= 0) {
                    Matcher nbt = NBT_RULE.matcher(line.substring(0, equals).trim());
                    if (nbt.matches()) {
                        this.matches.put(line.substring(equals + 1).trim(), nbt.group(1));
                    }
                }
            }
        }
    }

    private static JsonArray latchAnimations(String file, int layerCount, JsonArray models) {
        // EMF runs the model for every packed layer. Draw only the last pass, tracking world and GUI separately.
        String prefix = "var.equipment3d_" + file;
        String cw = prefix + "_cw";
        String tw = prefix + "_tw";
        String cg = prefix + "_cg";
        String tg = prefix + "_tg";
        JsonObject animations = new JsonObject();
        animations.addProperty(cw, "if(is_in_gui, " + cw + ", if(" + tw + " != time, 1, " + cw + " + 1))");
        animations.addProperty(tw, "if(is_in_gui, " + tw + ", time)");
        animations.addProperty(cg, "if(is_in_gui, if(" + tg + " != time, 1, " + cg + " + 1), " + cg + ")");
        animations.addProperty(tg, "if(is_in_gui, time, " + tg + ")");
        String visible = "ifb(is_in_gui, " + cg + " >= " + layerCount + ", " + cw + " >= " + layerCount + ")";
        for (JsonElement model : models) {
            animations.addProperty(model.getAsJsonObject().get("id").getAsString() + ".visible", visible);
        }
        return GsonHelper.createArray(animations);
    }

    private JsonObject compilePart(int index) {
        Equipment3DModel.Group group = this.groups[index];
        Equipment3DModel.Transform transform = group.transform();
        double[] pivot = group.origin();
        if ((this.playerRig || this.baby) && index == 8) {
            pivot = this.groups[0] == null ? BODY_ORIGIN : this.groups[0].origin();
        }
        double[] origin = transform.point(pivot);
        JsonObject part = new JsonObject();
        part.addProperty("part", this.names[index]);
        part.addProperty("id", this.names[index]);
        part.addProperty("invertAxis", "xy");
        part.add("translate", vector(-origin[0], -origin[1], -origin[2]));
        // Minecraft already applies the template's rest pose on the parent ModelPart.
        if (!group.restPose() && Equipment3DModel.nonZero(group.rotation())) {
            part.add("rotate", vector(group.rotation()));
        }
        this.populate(part, group, true, transform);
        return part;
    }

    private void populate(JsonObject model, Equipment3DModel.Group group, boolean rootPart, Equipment3DModel.Transform transform) {
        for (Equipment3DModel.Node node : group.children()) {
            if (node instanceof Equipment3DModel.Group child) {
                JsonObject bone = bone(child.name(), child.rotation());
                this.populate(bone, child, false, transform);
                double[] offset = rootPart ? transform.point(child.origin()) : transform.delta(child.origin(), group.origin());
                bone.add("translate", vector(offset));
                addChild(model, "submodels", bone);
            } else if (node instanceof Equipment3DModel.Cube cube) {
                if (stretched(cube)) {
                    this.textures.warn("resource_pack.equipment3d.emf.stretch", cube.name());
                }
                if (Equipment3DModel.nonZero(cube.rotation())) {
                    // CEM applies rotations to bones, so a rotated cube needs its own submodel.
                    JsonObject bone = bone(cube.name(), cube.rotation());
                    addChild(bone, "boxes", this.box(cube, cube.origin(), transform));
                    double[] offset = rootPart ? transform.point(cube.origin()) : transform.delta(cube.origin(), group.origin());
                    bone.add("translate", vector(offset));
                    addChild(model, "submodels", bone);
                } else {
                    addChild(model, "boxes", this.box(cube, rootPart ? null : group.origin(), transform));
                }
            }
        }
    }

    private static JsonObject bone(String name, double[] rotation) {
        JsonObject bone = new JsonObject();
        if (!name.isBlank()) {
            bone.addProperty("id", name);
        }
        bone.addProperty("invertAxis", "xy");
        if (Equipment3DModel.nonZero(rotation)) {
            bone.add("rotate", vector(rotation));
        }
        return bone;
    }

    private JsonObject box(Equipment3DModel.Cube cube, @Nullable double[] reference, Equipment3DModel.Transform transform) {
        double[] from = reference == null ? transform.point(cube.from()) : transform.delta(cube.from(), reference);
        double[] size = transform.delta(cube.to(), cube.from());
        JsonObject box = new JsonObject();
        JsonArray coordinates = vector(
                from[0],
                from[1],
                from[2],
                size[0],
                size[1],
                size[2]
        );
        box.add("coordinates", coordinates);
        for (Map.Entry<String, Equipment3DModel.FaceDef> entry : cube.faces().entrySet()) {
            Equipment3DModel.FaceDef face = entry.getValue();
            Equipment3DCemSkin.Placement placement = this.skin.placements()[face.texture()];
            if (placement == null) {
                continue;
            }
            if (face.rotation() != 0) {
                this.textures.warn("resource_pack.equipment3d.emf.uv_rotation", entry.getKey(), cube.name());
            }
            String key = "uv" + StringUtils.capitalize(entry.getKey(), Locale.ROOT);
            box.add(key, uv(face.uv(), placement.scaleX(), placement.scaleY(), placement.top()));
        }
        if (cube.inflate() != 0) {
            double x = cube.inflate() / transform.scale()[0];
            double y = cube.inflate() / transform.scale()[1];
            double z = cube.inflate() / transform.scale()[2];
            if (Math.abs(x - y) < 1e-9 && Math.abs(y - z) < 1e-9) {
                box.addProperty("sizeAdd", rounded(x));
            } else {
                box.addProperty("sizeAddX", rounded(x));
                box.addProperty("sizeAddY", rounded(y));
                box.addProperty("sizeAddZ", rounded(z));
            }
        }
        return box;
    }

    private static void addChild(JsonObject model, String key, JsonObject child) {
        model.asMap().computeIfAbsent(key, ignored -> new JsonArray()).getAsJsonArray().add(child);
    }

    private static final class PlayerRig {
        private static final JsonArray MODELS = GsonHelper.readJsonFromResource("/equipment3d/fa_player_rig.json").getAsJsonArray();
    }
}
