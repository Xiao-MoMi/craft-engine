package net.momirealms.craftengine.core.font;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.momirealms.craftengine.core.plugin.network.IllegalCharacterProcessResult;
import net.momirealms.craftengine.core.plugin.network.NetworkManager;
import org.ahocorasick.trie.PayloadEmit;
import org.ahocorasick.trie.PayloadTrie;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class EmojiTextRenderer {
    private static final Key DEFAULT_FONT = Key.key("minecraft:default");
    private final PayloadTrie<Emoji> trie;
    private final Function<Emoji, Component> replacement;
    private final NetworkManager filter;
    private Map<Emoji, Component> replacements;
    private int remaining;

    EmojiTextRenderer(@Nullable PayloadTrie<Emoji> trie, int remaining, Function<Emoji, Component> replacement, @Nullable NetworkManager filter) {
        this.trie = trie;
        this.remaining = remaining;
        this.replacement = replacement;
        this.filter = filter;
    }

    Component render(Component original, boolean inheritedDefaultFont) {
        if (this.filter == null && (this.remaining <= 0 || this.trie == null)) {
            return original;
        }
        Key font = original.font();
        boolean defaultFont = font == null ? inheritedDefaultFont : DEFAULT_FONT.equals(font);
        Component result = original;
        if (original instanceof TextComponent text) {
            result = this.renderText(text, defaultFont);
        } else if (original instanceof TranslatableComponent translation) {
            List<TranslationArgument> args = translation.arguments();
            List<TranslationArgument> updated = null;
            for (int i = 0; i < args.size(); i++) {
                if (args.get(i).value() instanceof Component argument) {
                    Component rendered = this.render(argument, defaultFont);
                    if (rendered != argument) {
                        if (updated == null) {
                            updated = new ArrayList<>(args);
                        }
                        updated.set(i, TranslationArgument.component(rendered));
                    }
                }
            }
            if (updated != null) {
                result = translation.arguments(updated);
            }
        }

        // Only visit original children. Inserted emoji and their hover text are already rendered.
        List<Component> children = original.children();
        int offset = result.children().size() - children.size();
        List<Component> updated = null;
        for (int i = 0; i < children.size(); i++) {
            Component child = children.get(i);
            Component rendered = this.render(child, defaultFont);
            if (rendered != child) {
                if (updated == null) {
                    updated = new ArrayList<>(result.children());
                }
                updated.set(offset + i, rendered);
            }
        }
        return updated == null ? result : result.children(updated);
    }

    private Component renderText(TextComponent original, boolean defaultFont) {
        String content = original.content();
        if (content.isEmpty()) {
            return original;
        }
        if (this.filter != null) {
            if (defaultFont) {
                IllegalCharacterProcessResult filtered = this.filter.processIllegalCharacters(content);
                if (filtered.has()) {
                    content = filtered.text();
                }
            } else {
                content = this.filter.filterNetworkTags(content, '*');
            }
        }

        TextComponent.Builder builder = null;
        int copied = 0;
        if (defaultFont && this.remaining > 0 && this.trie != null) {
            for (PayloadEmit<Emoji> match : this.trie.parseText(content)) {
                Emoji emoji = match.getPayload();
                if (this.replacements == null) {
                    this.replacements = new HashMap<>();
                }
                if (!this.replacements.containsKey(emoji)) {
                    this.replacements.put(emoji, this.replacement.apply(emoji));
                }
                Component replacement = this.replacements.get(emoji);
                if (replacement == null) {
                    continue;
                }
                if (builder == null) {
                    builder = Component.text().style(original.style()).content(content.substring(0, match.getStart()));
                } else if (copied < match.getStart()) {
                    builder.append(Component.text(content.substring(copied, match.getStart())));
                }
                builder.append(replacement);
                copied = match.getEnd() + 1;
                if (--this.remaining == 0) {
                    break;
                }
            }
        }
        if (builder == null) {
            return content.equals(original.content()) ? original : original.content(content);
        }
        if (copied < content.length()) {
            builder.append(Component.text(content.substring(copied)));
        }
        // Original children inherit the original style even when the entire node matched.
        return builder.append(original.children()).build();
    }
}
