package net.momirealms.craftengine.core.pack.equipment3d;

import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

record Equipment3DProfile(String type, Map<String, Integer> aliases, List<Piece> pieces) {
    private static final Catalog CATALOG = GsonHelper.get().fromJson(GsonHelper.readJsonFromResource("/equipment3d/profiles.json"), Catalog.class);
    private static final Pattern SEPARATORS = Pattern.compile("[ -]+");

    static int layerId(String layer) {
        return CATALOG.layerIds.get(layer);
    }

    static boolean neighbourLookup(String layer) {
        return CATALOG.neighbourLayers.contains(layer);
    }

    static String normalize(String name) {
        return SEPARATORS.matcher(name.trim().toLowerCase(Locale.ROOT)).replaceAll("_");
    }

    int nameToPart(String name) {
        return this.aliases.getOrDefault(normalize(name), -1);
    }

    List<Piece> pieces(boolean helmetAsArmor) {
        if (!helmetAsArmor && this.type.equals("humanoid")) {
            return this.pieces.subList(1, this.pieces.size());
        }
        return this.pieces;
    }

    @Nullable
    static Equipment3DProfile root(String name) {
        String type = name.toLowerCase(Locale.ROOT);
        if (type.endsWith("_body") && CATALOG.layerIds.containsKey(type)) {
            type = type.substring(0, type.length() - 5);
        }
        return CATALOG.profiles.get(type);
    }

    static Equipment3DProfile detect(String declared, Set<String> names) {
        Equipment3DProfile profile = CATALOG.profiles.get(declared);
        return profile != null ? profile : CATALOG.profiles.get(inferType(names));
    }

    private static String inferType(Set<String> names) {
        if (names.contains("right_wing") || names.contains("left_wing") || names.contains("right_elytra") || names.contains("left_elytra")) {
            return "wings";
        }
        if (names.contains("lower_mouth") && names.contains("inner_mouth") && names.contains("shell")) {
            return "nautilus";
        }
        if (names.contains("goggles") && names.contains("harness")) {
            return "happy_ghast";
        }
        if (names.contains("right_top_bristle") || names.contains("left_top_bristle")) {
            return "strider_saddle";
        }
        if (names.contains("hump") || names.contains("reins") || names.contains("bridle")) {
            return "camel_saddle";
        }
        if ((names.contains("left_chest") || names.contains("right_chest")) && !names.contains("head_parts")) {
            return "llama";
        }
        if (names.contains("head_saddle") || names.contains("mouth_saddle_wrap")) {
            return "horse_saddle";
        }
        if (names.contains("upper_body") || names.contains("real_head") || names.contains("real_tail")) {
            return "wolf";
        }
        if ((names.contains("right_front_leg") || names.contains("left_front_leg")) && (names.contains("right_hind_leg") || names.contains("left_hind_leg"))) {
            return "horse";
        }
        return "humanoid";
    }

    record Piece(
            String pieceKey,
            String layer,
            int[] carrierUv,
            int[] allowed,
            List<Carrier> carrier,
            boolean waistBody
    ) {
        boolean hasUniqueSides(int box) {
            // Only these heads have four distinct side UVs regardless of optional chests and reins.
            return switch (this.layer) {
                case "llama_body" -> box == 0;
                case "camel_saddle", "camel_husk_saddle" -> box == 4;
                case "horse_saddle", "donkey_saddle", "mule_saddle", "skeleton_horse_saddle", "zombie_horse_saddle" -> box == 2;
                default -> false;
            };
        }
    }

    record Carrier(
            int part,
            boolean flipXY,
            double[] offset,
            double[] anchors,
            double[] spans,
            double height,
            int maxFaces
    ) {
    }

    private record Catalog(Map<String, Integer> layerIds, Set<String> neighbourLayers, Map<String, Equipment3DProfile> profiles) {
    }
}
