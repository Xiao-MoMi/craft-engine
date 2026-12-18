package net.momirealms.craftengine.core.plugin.network;

import com.google.gson.JsonElement;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.momirealms.craftengine.core.font.BitmapImage;
import net.momirealms.craftengine.core.font.Image;
import net.momirealms.craftengine.core.font.OffsetFont;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.network.mod.CustomPackets;
import net.momirealms.craftengine.core.plugin.text.component.ComponentProvider;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.MiscUtils;
import net.momirealms.sparrow.message.internal.parser.Token;
import net.momirealms.sparrow.message.internal.parser.TokenParser;

import java.util.*;

public abstract class AbstractNetworkManager implements NetworkManager {
    protected Map<String, ComponentProvider> networkTagMapper = new HashMap<>(1024);
    protected final CraftEngine plugin;

    public AbstractNetworkManager(CraftEngine plugin) {
        this.plugin = plugin;
        CustomPackets.init();
    }

    @Override
    public void unload() {
        this.networkTagMapper.clear();
    }

    @Override
    public void delayedLoad() {
        this.registerImageTags();
        this.registerShiftTags();
        this.registerGlobalTags();
        this.registerL10nTags();
    }

    private static final Set<String> NETWORK_TAGS = MiscUtils.init(new HashSet<>(), it -> {
        it.add("image");
        it.add("glyph");
        it.add("l10n");
        it.add("shift");
        it.add("offset");
        it.add("global");
        it.add("papi");
    });

    private static String globalTag(String text) {
        return "<global:" + text + ">";
    }

    private static String l10nTag(String text) {
        return "<l10n:" + text + ">";
    }

    private void registerL10nTags() {
        for (String key : this.plugin.translationManager().translationKeys()) {
            String l10nTag = l10nTag(key);
            this.networkTagMapper.put(l10nTag, ComponentProvider.l10n(key));
        }
    }

    private void registerGlobalTags() {
        for (Map.Entry<String, String> entry : this.plugin.globalVariableManager().globalVariables().entrySet()) {
            String globalTag = globalTag(entry.getKey());
            this.networkTagMapper.put(globalTag, ComponentProvider.miniMessageOrConstant(entry.getValue()));
        }
    }

    private void registerShiftTags() {
        OffsetFont offsetFont = this.plugin.fontManager().offsetFont();
        if (offsetFont.mode() == OffsetFont.Mode.DISABLED) {
            return;
        }
        for (int i = -256; i <= 256; i++) {
            ComponentProvider provider = ComponentProvider.constant(offsetFont.createOffset(i));
            this.networkTagMapper.put("<shift:" + i + ">", provider);
            this.networkTagMapper.put("<offset:" + i + ">", provider);
        }
    }

    private void cacheImageTags(String args, ComponentProvider provider) {
        this.networkTagMapper.put("<image:" + args + ">", provider);
        this.networkTagMapper.put("<glyph:" + args + ">", provider);
    }

    private void registerImageTags() {
        for (Map.Entry<Key, Image> entry : this.plugin.fontManager().loadedImages().entrySet()) {
            Key key = entry.getKey();
            Image image = entry.getValue();
            String id = key.toString();
            ComponentProvider provider = ComponentProvider.constant(image.componentAt(0, 0));
            this.cacheImageTags(id, provider);
            this.cacheImageTags(key.value(), provider);
            if (image instanceof BitmapImage bitmapImage) {
                for (int row = 0; row < bitmapImage.rows(); row++) {
                    String rowArgs = id + ":" + row;
                    ComponentProvider rowProvider = row == 0 ? provider : ComponentProvider.constant(bitmapImage.componentAt(row, 0));
                    this.cacheImageTags(rowArgs, rowProvider);
                    this.cacheImageTags(rowArgs + ":0", rowProvider);
                    for (int column = 1; column < bitmapImage.columns(); column++) {
                        this.cacheImageTags(rowArgs + ":" + column, ComponentProvider.constant(bitmapImage.componentAt(row, column)));
                    }
                }
            }
        }
    }

    private boolean hasTagFast(String text) {
        if (text == null || text.length() < 2) return false;
        int lt = text.indexOf('<');
        if (lt < 0) return false;
        return text.indexOf('>', lt + 1) >= 0;
    }

    @SuppressWarnings("UnstableApiUsage")
    @Override
    public boolean hasNetworkTag(String text) {
        // 避免产生列表分配
        if (!hasTagFast(text)) {
            return false;
        }
        List<Token> root = TokenParser.tokenize(text, true);
        for (final Token token : root) {
            switch (token.type()) {
                case TEXT: break;
                case OPEN_TAG:
                case CLOSE_TAG:
                case OPEN_CLOSE_TAG:
                    if (token.childTokens().isEmpty()) {
                        continue;
                    }
                    final String sanitized = TokenParser.TagProvider.sanitizePlaceholderName(token.childTokens().getFirst().get(text).toString());
                    if (NETWORK_TAGS.contains(sanitized)) {
                        return true;
                    }
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported token type " + token.type());
            }
        }
        return false;
    }

    @Override
    public Map<String, ComponentProvider> matchNetworkTags(String text) {
        Map<String, ComponentProvider> tags = matchNetworkTags(text, null);
        return tags == null ? Collections.emptyMap() : tags;
    }

    @Override
    public Map<String, ComponentProvider> matchNetworkTags(JsonElement json) {
        Map<String, ComponentProvider> tags = matchNetworkTags(json, null);
        return tags == null ? Collections.emptyMap() : tags;
    }

    private Map<String, ComponentProvider> matchNetworkTags(JsonElement json, Map<String, ComponentProvider> tags) {
        if (json == null || json.isJsonNull()) {
            return tags;
        }
        if (json.isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray()) {
                tags = matchNetworkTags(element, tags);
            }
        } else if (json.isJsonObject()) {
            for (JsonElement value : json.getAsJsonObject().asMap().values()) {
                tags = matchNetworkTags(value, tags);
            }
        } else if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            tags = matchNetworkTags(json.getAsString(), tags);
        }
        return tags;
    }

    @SuppressWarnings("UnstableApiUsage")
    private Map<String, ComponentProvider> matchNetworkTags(String text, Map<String, ComponentProvider> tags) {
        if (!hasTagFast(text)) {
            return tags;
        }
        List<Token> root = TokenParser.tokenize(text, true);
        for (final Token token : root) {
            switch (token.type()) {
                case TEXT: break;
                case OPEN_TAG:
                case CLOSE_TAG:
                case OPEN_CLOSE_TAG:
                    if (token.childTokens().isEmpty()) {
                        continue;
                    }
                    final String sanitized = TokenParser.TagProvider.sanitizePlaceholderName(token.childTokens().getFirst().get(text).toString());
                    if (NETWORK_TAGS.contains(sanitized)) {
                        String tag = text.substring(token.startIndex(), token.endIndex());
                        if (tags == null) {
                            tags = new Object2ObjectOpenHashMap<>(4);
                        }
                        tags.computeIfAbsent(tag, k -> {
                            ComponentProvider provider = this.networkTagMapper.get(k);
                            if (provider != null) {
                                return provider;
                            }
                            return ComponentProvider.miniMessage(k);
                        });
                    }
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported token type " + token.type());
            }
        }
        return tags;
    }

    @Override
    public IllegalCharacterProcessResult processIllegalCharacters(String raw, char replacement) {
        String filtered = this.filterNetworkTags(raw, replacement);
        if (this.plugin.fontManager().isDefaultFontInUse()) {
            StringBuilder result = null;
            int copied = 0;
            for (int index = 0; index < filtered.length();) {
                int codepoint = filtered.codePointAt(index);
                int next = index + Character.charCount(codepoint);
                if (this.plugin.fontManager().isIllegalCodepoint(codepoint)) {
                    if (result == null) {
                        result = new StringBuilder(filtered.length());
                    }
                    result.append(filtered, copied, index).append(replacement);
                    copied = next;
                }
                index = next;
            }
            if (result != null) {
                return IllegalCharacterProcessResult.has(result.append(filtered, copied, filtered.length()).toString());
            }
        }
        return filtered.equals(raw) ? IllegalCharacterProcessResult.not() : IllegalCharacterProcessResult.has(filtered);
    }
}
