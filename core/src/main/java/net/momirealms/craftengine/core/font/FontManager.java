package net.momirealms.craftengine.core.font;

import com.google.common.collect.Maps;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.Manageable;
import net.momirealms.craftengine.core.plugin.command.Suggestion;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.plugin.config.ConfigParser;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.FormatUtils;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface FontManager extends Manageable {
    Key DEFAULT_FONT = Key.of("minecraft:default");
    String BYPASS_BOOK = "craftengine.filter.bypass.book";
    String BYPASS_SIGN = "craftengine.filter.bypass.sign";
    String BYPASS_CHAT = "craftengine.filter.bypass.chat";
    String BYPASS_COMMAND = "craftengine.filter.bypass.command";
    String BYPASS_ANVIL = "craftengine.filter.bypass.anvil";

    default EmojiComponentProcessResult replaceComponentEmoji(@NotNull Component text, @Nullable Player player, @Nullable EmojiUseCase useCase) {
        return replaceComponentEmoji(text, player, Config.maxEmojisPerParse(), useCase);
    }

    default EmojiComponentProcessResult replaceComponentEmoji(@NotNull Component text, @Nullable Player player, int maxTimes, @Nullable EmojiUseCase useCase) {
        return replaceComponentEmoji(text, player, AdventureHelper.plainTextContent(text), maxTimes, useCase);
    }

    default EmojiComponentProcessResult replaceComponentEmoji(@NotNull Component text, @Nullable Player player, String raw, @Nullable EmojiUseCase useCase) {
        return replaceComponentEmoji(text, player, raw, Config.maxEmojisPerParse(), useCase);
    }

    EmojiComponentProcessResult replaceComponentEmoji(@NotNull Component text, @Nullable Player player, @NotNull String raw, int maxTimes, @Nullable EmojiUseCase useCase);

    OffsetFont offsetFont();

    Map<Key, Emoji> emojis();

    ConfigParser[] parsers();

    default EmojiTextProcessResult replaceMiniMessageEmoji(@NotNull String miniMessage, @Nullable Player player, @Nullable EmojiUseCase useCase) {
        return replaceMiniMessageEmoji(miniMessage, player, Config.maxEmojisPerParse(), useCase);
    }

    EmojiTextProcessResult replaceMiniMessageEmoji(@NotNull String miniMessage, @Nullable Player player, int maxTimes, @Nullable EmojiUseCase useCase);

    default EmojiTextProcessResult replaceJsonEmoji(@NotNull String json, @Nullable Player player, @Nullable EmojiUseCase useCase) {
        return replaceJsonEmoji(json, player, Config.maxEmojisPerParse(), useCase);
    }

    EmojiTextProcessResult replaceJsonEmoji(@NotNull String jsonText, @Nullable Player player, int maxTimes, @Nullable EmojiUseCase useCase);

    boolean isDefaultFontInUse();

    boolean isIllegalCodepoint(int codepoint);

    Collection<Font> fonts();

    Map<Key, BitmapImage> loadedBitmapImages();

    Map<Key, Image> loadedImages();

    Map<Key, Image> bedrockUiImages();

    default Map<Key, BedrockImageRenderMode> bedrockImageModes() {
        return Maps.transformValues(this.bedrockUiImages(), image -> BedrockImageRenderMode.IMAGE);
    }

    Optional<BitmapImage> bitmapImageByCodepoint(Key font, int codepoint);

    default Optional<BitmapImage> bitmapImageByChars(Key font, char[] chars) {
        return bitmapImageByCodepoint(font, CharacterUtils.charsToCodePoint(chars));
    }

    Optional<BitmapImage> bitmapImageById(Key imageId);

    Optional<Image> imageById(Key id);

    Optional<Font> fontById(Key font);

    Collection<Suggestion> cachedImagesSuggestions();

    int codepointByImageId(Key imageId, int x, int y);

    default int codepointByImageId(Key imageId) {
        return this.codepointByImageId(imageId, 0, 0);
    }

    default char[] charsByImageId(Key imageId) {
        return charsByImageId(imageId, 0, 0);
    }

    default char[] charsByImageId(Key imageId, int x, int y) {
        return Character.toChars(this.codepointByImageId(imageId, x, y));
    }

    String createOffsets(int offset, FontTagFormatter tagFormatter);

    default String createMiniMessageOffsets(int offset) {
        return createOffsets(offset, FormatUtils::miniMessageFont);
    }

    default String createMineDownOffsets(int offset) {
        return createOffsets(offset, FormatUtils::mineDownFont);
    }

    default String createRawOffsets(int offset) {
        return createOffsets(offset, (raw, font) -> raw);
    }

    void refreshEmojiSuggestions(@NotNull Player player);

    List<String> getEmojiSuggestions(@NotNull Player player);

    void addEmojiSuggestions(@Nullable Player player);

    void removeEmojiSuggestions(@Nullable Player player);
}
