package net.momirealms.craftengine.core.pack.bedrock.output;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.momirealms.craftengine.bedrock.RegistrationPlanKind;
import net.momirealms.craftengine.core.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.momirealms.craftengine.bedrock.BedrockPackLayout.*;

final class BedrockIdentityObfuscator {
    private static final String QUOTED_ID_PREFIX = "'" + ID_PREFIX;
    private static final String QUOTED_GEYSER_BLOCK_PREFIX = "'" + GEYSER_CUSTOM_BLOCK_PREFIX;
    private static final Pattern MOLANG_IDENTIFIER = Pattern.compile("'((?:" + ID_PREFIX + "|" + GEYSER_CUSTOM_BLOCK_PREFIX + ")[a-z0-9_./-]+)'");

    private BedrockIdentityObfuscator() {
    }

    static Map<String, String> rewritePlans(Path pack, Path data, BedrockRegistrationPlans plans, Map<String, String> resources) throws IOException {
        SecureRandom random = new SecureRandom();
        Map<String, String> blockNames = randomNames(plans.blocks(), PATH_PREFIX + "b", random);
        Map<String, String> clientIds = randomNames(plans.items(), ID_PREFIX + "i", random);
        Map<String, String> icons = BedrockAtlasObfuscator.obfuscateItems(pack);
        Map<String, String> tiles = BedrockAtlasObfuscator.obfuscateTerrain(pack);
        plans.finishBlocks(data, blockNames, tiles, resources);
        if (!clientIds.isEmpty() || !blockNames.isEmpty() || !icons.isEmpty()) {
            BedrockRegistrationPlans.rewrite(data, RegistrationPlanKind.ITEM, entry -> {
                GsonHelper.replaceStringValues(entry, BEDROCK_IDENTIFIER, clientIds);
                for (JsonElement branch : entry.getAsJsonArray(VARIANTS)) {
                    JsonObject variant = branch.getAsJsonObject();
                    JsonObject resource = variant.getAsJsonObject(RESOURCES);
                    // 图集按原始变体标识符建立，客户端标识符替换必须在图标查找之后。
                    String id = variant.get(BEDROCK_IDENTIFIER).getAsString();
                    String icon = icons.get(id);
                    if (icon != null) {
                        resource.addProperty(ICON, icon);
                    }
                    String dyed = icons.get(dyedIconKey(id));
                    if (dyed != null) {
                        resource.addProperty(DYED_ICON, dyed);
                    }
                    GsonHelper.replaceStringValues(variant, BEDROCK_IDENTIFIER, clientIds);
                    GsonHelper.replaceStringValues(variant, HEAD_IDENTIFIER, clientIds);
                    GsonHelper.replaceStringValues(resource, DISPLAY_BLOCK, blockNames);
                }
            });
        }
        if (!clientIds.isEmpty()) {
            rewriteItemLookup(data.resolve(MODEL_DISPLAYS), clientIds, "items", "entity_items");
            rewriteItemLookup(data.resolve(ELYTRA_VARIANTS), clientIds);
        }
        blockNames.forEach((original, alias) -> clientIds.put(GEYSER_CUSTOM_BLOCK_PREFIX + original, GEYSER_CUSTOM_BLOCK_PREFIX + alias));
        return clientIds;
    }

    private static void rewriteItemLookup(Path file, Map<String, String> itemAliases, String... sections) throws IOException {
        if (Files.notExists(file)) {
            return;
        }
        JsonObject document = GsonHelper.readJsonFromFile(file).getAsJsonObject();
        boolean changed = sections.length == 0 && GsonHelper.replaceStringKeys(document, itemAliases);
        for (String section : sections) {
            JsonObject lookup = document.getAsJsonObject(section);
            if (lookup != null) {
                changed |= GsonHelper.replaceStringKeys(lookup, itemAliases);
            }
        }
        if (changed) {
            GsonHelper.writeJsonFile(document, file);
        }
    }

    private static Map<String, String> randomNames(Set<String> originals, String prefix, SecureRandom random) {
        Map<String, String> aliases = HashMap.newHashMap(originals.size());
        Set<String> used = new HashSet<>(originals);
        long bound = Math.max(36L * 36 * 36 * 36, 8L * originals.size());
        for (String original : originals) {
            String name;
            do {
                name = prefix + Long.toString(random.nextLong(bound), 36);
            } while (!used.add(name));
            aliases.put(original, name);
        }
        return aliases;
    }

    @Nullable
    static String rewriteMolang(String value, Map<String, String> aliases) {
        if (aliases.isEmpty() || (!value.contains(QUOTED_ID_PREFIX) && !value.contains(QUOTED_GEYSER_BLOCK_PREFIX))) {
            return null;
        }
        Matcher matcher = MOLANG_IDENTIFIER.matcher(value);
        StringBuilder result = null;
        while (matcher.find()) {
            String alias = aliases.get(matcher.group(1));
            if (alias == null) {
                continue;
            }
            if (result == null) {
                result = new StringBuilder(value.length());
            }
            matcher.appendReplacement(result, "'" + alias + "'");
        }
        return result == null ? null : matcher.appendTail(result).toString();
    }
}
