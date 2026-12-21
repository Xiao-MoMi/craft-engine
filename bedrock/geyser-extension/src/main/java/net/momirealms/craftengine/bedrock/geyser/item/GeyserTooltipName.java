package net.momirealms.craftengine.bedrock.geyser.item;

import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.text.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.BedrockTooltip;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bedrock.text.ContainerTitleLayout;
import net.momirealms.craftengine.bedrock.text.InlineIcon;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

record GeyserTooltipName(String text, BedrockTooltip.NameLayout layout, List<InlineIcon> entries) {

    @Nullable
    static GeyserTooltipName create(GeyserGlyphData glyphs, List<GuiTitlePart> parts, String locale) {
        ContainerTitleLayout.MeasuredLayout layout;
        try {
            layout = glyphs.layout().layoutTooltipName(parts, glyphs.verticalOffsets());
        } catch (UnsupportedOperationException unsupported) {
            return null;
        }
        int count = layout.layers().size();
        if (count == 0 || count > InlineIcon.MAX_IMAGES || layout.width() > BedrockTooltip.MAX_NAME_WIDTH) {
            return null;
        }
        List<InlineIcon> entries = new ArrayList<>(count);
        StringBuilder name = new StringBuilder();
        int bytes = 0;
        for (int index = 0; index < count; index++) {
            List<ContainerTitleLayout.Run> runs = layout.layers().get(index);
            if (runs.isEmpty()) {
                return null;
            }
            int x = Math.round(layout.halfLeft()[index] * 0.5f);
            int y = layout.baselines() == null ? 0 : -layout.baselines()[index];
            if (runs.getFirst().image()) {
                InlineIcon.Image image = glyphs.inlineImage(runs.getFirst().text());
                entries.add(new InlineIcon(x, y + 7 - image.ascent(), image));
                continue;
            }
            String text = GeyserTextParts.serializeLayer(runs, parts, locale);
            int length = ContainerTitleCodec.utf8Length(text, 0);
            if (length == 0 || bytes + length > ContainerTitleCodec.MAX_BYTES || text.contains(BedrockTooltip.NAME_END)) {
                return null;
            }
            entries.add(new InlineIcon(x, y, "", bytes, length));
            name.append(text);
            bytes += length;
        }
        if (bytes == 0) {
            return null;
        }
        return new GeyserTooltipName(name.append(BedrockTooltip.NAME_END).toString(), new BedrockTooltip.NameLayout(bytes, Math.max(2, layout.width())), entries);
    }
}
