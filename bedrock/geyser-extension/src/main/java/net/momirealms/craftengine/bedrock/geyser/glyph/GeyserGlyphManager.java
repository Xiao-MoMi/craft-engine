package net.momirealms.craftengine.bedrock.geyser.glyph;

import net.momirealms.craftengine.bedrock.geyser.proxy.text.MessageTranslatorProxy;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserAdventureHelper;
import org.jetbrains.annotations.Nullable;

public final class GeyserGlyphManager {
    private GeyserGlyphData glyphs;
    @Nullable
    private GeyserChat chat;
    private Object originalSerializer;
    private Object installedSerializer;

    public GeyserGlyphManager() {
        GeyserAdventureHelper.disableLegacyFormattingWarning();
    }

    // 替换掉 geyser 的旧版文本序列化器
    public void load(GeyserGlyphData glyphs, boolean chatImages) {
        this.disable();
        this.glyphs = glyphs;
        boolean images = chatImages && glyphs.hasImages();
        this.chat = images || glyphs.hasChatSpaces() ? new GeyserChat(images) : null;
        if (this.chat != null || !glyphs.replacements().isEmpty()) {
            this.originalSerializer = MessageTranslatorProxy.INSTANCE.bedrockSerializer();
            this.installedSerializer = new GeyserGlyphSerializer(this.originalSerializer, glyphs, this.chat).wrap();
            MessageTranslatorProxy.INSTANCE.bedrockSerializer(this.installedSerializer);
        }
    }

    public GeyserGlyphData glyphs() {
        return this.glyphs;
    }

    @Nullable
    public GeyserChat chat() {
        return this.chat;
    }

    public void disable() {
        if (this.installedSerializer != null && MessageTranslatorProxy.INSTANCE.bedrockSerializer() == this.installedSerializer) {
            MessageTranslatorProxy.INSTANCE.bedrockSerializer(this.originalSerializer);
        }
        this.installedSerializer = null;
        this.originalSerializer = null;
        this.chat = null;
    }
}
