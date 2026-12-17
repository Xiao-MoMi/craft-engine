package net.momirealms.craftengine.bedrock.geyser.playerlist;

import net.momirealms.craftengine.bedrock.GuiTitlePart;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
import net.momirealms.craftengine.bedrock.geyser.proxy.scoreboard.TeamPacketProxy;
import net.momirealms.craftengine.bedrock.geyser.proxy.text.*;
import net.momirealms.craftengine.bedrock.geyser.util.GeyserTextParts;
import net.momirealms.craftengine.bedrock.text.*;
import org.geysermc.geyser.text.ChatColor;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetPlayerTeamPacket;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class PlayerListFormatter {
    private static final String DEFAULT_FONT = "minecraft:default";
    private final GeyserGlyphData glyphs;
    private final boolean enabled;
    private final Map<String, TeamText> teams = new HashMap<>();

    PlayerListFormatter(GeyserGlyphData glyphs) {
        this.glyphs = glyphs;
        this.enabled = glyphs.hasImages() || glyphs.hasNegativeSpaces();
    }

    void clear() {
        this.teams.clear();
    }

    void updateTeam(ClientboundSetPlayerTeamPacket packet) {
        if (!this.enabled) {
            return;
        }
        String name = packet.getTeamName();
        switch (packet.getAction()) {
            case CREATE, UPDATE -> {
                int color = 0xffffff;
                if (packet.getColor() != null) {
                    String legacy = ChatColor.chatColorFor(packet.getColor());
                    Object colored = LegacyComponentSerializerProxy.INSTANCE.deserialize(MessageTranslatorProxy.INSTANCE.bedrockSerializer(), legacy + "x");
                    Object own = AdventureStyleProxy.INSTANCE.color(AdventureComponentProxy.INSTANCE.style(colored));
                    if (own != null) {
                        color = AdventureTextColorProxy.INSTANCE.value(own);
                    }
                }
                Object prefix = TeamPacketProxy.INSTANCE.prefix(packet);
                Object suffix = TeamPacketProxy.INSTANCE.suffix(packet);
                this.teams.put(name, new TeamText(prefix, suffix, color));
            }
            case REMOVE -> {
                this.teams.remove(name);
            }
        }
    }

    @Nullable
    PlayerListText teamName(String team, String name, boolean spectator, String locale) {
        TeamText style = this.teams.get(team);
        if (style == null) {
            return null;
        }
        List<GuiTitlePart> parts = new ArrayList<>(3);
        int decorations = spectator ? 16 : 0;
        if (!GeyserTextParts.collectParts(
                style.prefix,
                DEFAULT_FONT,
                style.color,
                decorations,
                parts,
                locale
        )) {
            return null;
        }
        parts.add(new GuiTitlePart(DEFAULT_FONT, name, style.color, decorations));
        if (!GeyserTextParts.collectParts(
                style.suffix,
                DEFAULT_FONT,
                style.color,
                decorations,
                parts,
                locale
        )) {
            return null;
        }
        return this.format(parts, false, locale);
    }

    @Nullable
    PlayerListText component(Object component, boolean banner, boolean spectator, String locale) {
        if (!this.enabled) {
            return null;
        }
        List<GuiTitlePart> parts = new ArrayList<>();
        if (!GeyserTextParts.collectParts(
                component,
                DEFAULT_FONT,
                0xffffff,
                spectator ? 16 : 0,
                parts,
                locale
        )) {
            return null;
        }
        return this.format(parts, banner, locale);
    }

    @Nullable
    private PlayerListText format(List<GuiTitlePart> parts, boolean banner, String locale) {
        boolean negative = this.glyphs.hasNegativeAdvance(parts);
        if (!negative && (!this.glyphs.hasImages() || !this.glyphs.layout().hasMenuImage(parts, false))) {
            return null;
        }
        if (!banner) {
            for (int i = 0; i < parts.size(); i++) {
                GuiTitlePart part = parts.get(i);
                if (part.text().indexOf('\n') >= 0) {
                    parts.set(i, withText(part, part.text().replace('\n', ' ')));
                }
            }
            return new PlayerListText("", List.of(this.line(parts, locale, negative)));
        }
        List<PlayerListText.Line> lines = new ArrayList<>();
        List<GuiTitlePart> row = new ArrayList<>(parts.size());
        for (GuiTitlePart part : parts) {
            String text = part.text();
            int from = 0;
            int newline;
            while ((newline = text.indexOf('\n', from)) >= 0) {
                row.add(withText(part, text.substring(from, newline)));
                lines.add(this.line(row, locale, negative));
                row.clear();
                from = newline + 1;
            }
            row.add(from == 0 ? part : withText(part, text.substring(from)));
        }
        lines.add(this.line(row, locale, negative));
        return new PlayerListText("", lines);
    }

    private static GuiTitlePart withText(GuiTitlePart part, String text) {
        return new GuiTitlePart(part.font(), text, part.color(), part.decorations(), part.shadow());
    }

    private PlayerListText.Line line(List<GuiTitlePart> parts, String locale, boolean mayHaveLayers) {
        LineBuilder line = new LineBuilder(locale, mayHaveLayers);
        boolean negative = false;
        for (int partIndex = 0; partIndex < parts.size(); partIndex++) {
            GuiTitlePart part = parts.get(partIndex);
            FontData.Font font = this.glyphs.font(part.font());
            boolean bold = (part.decorations() & 2) != 0;
            int baseline = this.glyphs.verticalOffset(part.font());
            for (int index = 0; index < part.text().length();) {
                int code = part.text().codePointAt(index);
                index += Character.charCount(code);
                String image = this.glyphs.image(part.font(), code);
                FontGlyph glyph = font.glyph(code);
                float advance = font.advance(code, bold);
                if (image != null) {
                    line.flush(part, partIndex);
                    line.image(part, image, baseline, glyph, code);
                } else if (glyph != null && !glyph.visible()) {
                    line.flush(part, partIndex);
                    negative |= advance < 0;
                } else {
                    if (line.run.isEmpty()) {
                        line.start = line.cursor;
                    }
                    line.run.appendCodePoint(glyph == null ? code : glyph.character(code));
                }
                line.cursor += advance;
            }
            line.flush(part, partIndex);
        }
        // 纯图片已有独立坐标。只有文字参与回退时才需要图文共用有序图层。
        List<PlayerListText.Layer> layers = negative && !line.label.text.isEmpty() ? this.layers(parts, line) : List.of();
        return line.finish(layers);
    }

    private List<PlayerListText.Layer> layers(List<GuiTitlePart> parts, LineBuilder line) {
        ContainerTitleLayout.MeasuredLayout layout;
        try {
            layout = this.glyphs.layout().positioned(parts, this.glyphs.verticalOffsets(), true);
        } catch (UnsupportedOperationException ignored) {
            return List.of();
        }
        if (layout.layers().size() > PlayerListOverlays.MAX_ELEMENTS) {
            return List.of();
        }
        List<PlayerListText.Layer> layers = new ArrayList<>(layout.layers().size());
        for (int index = 0; index < layout.layers().size(); index++) {
            List<ContainerTitleLayout.Run> runs = layout.layers().get(index);
            if (!runs.isEmpty()) {
                String text = runs.getFirst().image() ? runs.getFirst().text() : GeyserTextParts.serializeLayer(runs, parts, line.locale, line.serialized);
                layers.add(PlayerListText.Layer.of(layout, index, text));
            }
        }
        return layers;
    }

    private record TeamText(Object prefix, Object suffix, int color) {
    }

    private static final class LineBuilder {
        private final String locale;
        private final List<PlayerListText.Image> images = new ArrayList<>();
        private final StringBuilder run = new StringBuilder();
        private final Label label = new Label();
        private final Label fallback = new Label();
        @Nullable
        private final Map<ContainerTitleLayout.Run, String> serialized;
        private double start;
        private double cursor;

        private LineBuilder(String locale, boolean negative) {
            this.locale = locale;
            this.serialized = negative ? new HashMap<>(4) : null;
        }

        private void flush(GuiTitlePart part, int partIndex) {
            if (this.run.isEmpty()) {
                return;
            }
            String content = this.run.toString();
            String text;
            if (this.serialized != null && this.serialized.size() < PlayerListOverlays.MAX_ELEMENTS) {
                ContainerTitleLayout.Run key = new ContainerTitleLayout.Run(partIndex, content);
                text = this.serialized.get(key);
                if (text == null) {
                    text = GeyserTextParts.serializePart(part, content, this.locale);
                    this.serialized.put(key, text);
                }
            } else {
                text = GeyserTextParts.serializePart(part, content, this.locale);
            }
            this.label.append(text, this.start, this.cursor);
            this.fallback.append(text, this.start, this.cursor);
            this.run.setLength(0);
        }

        private void image(GuiTitlePart part, String descriptor, int baseline, @Nullable FontGlyph glyph, int code) {
            int ascent = GuiGlyphImage.ascent(descriptor);
            int halfX = (int) Math.rint((this.cursor + this.label.offset) * 2);
            this.images.add(new PlayerListText.Image(halfX, 7 - ascent - baseline, descriptor));
            if (glyph != null && glyph.usesAtlas(code)) {
                String mapped = Character.toString(glyph.character(code));
                String text = GeyserTextParts.serializePart(part, mapped, this.locale);
                this.fallback.append(text, this.cursor, this.cursor + glyph.renderedAdvance() + ((part.decorations() & 2) == 0 ? 0 : 1));
            }
        }

        private PlayerListText.Line finish(List<PlayerListText.Layer> layers) {
            int width = PlayerListFrame.boundedWidth(this.cursor);
            String text = this.label.finish(this.cursor);
            String fallback = this.fallback.finish(this.cursor);
            return new PlayerListText.Line(
                    text,
                    fallback,
                    width,
                    text.isEmpty() ? width : PlayerListFrame.boundedWidth(this.label.cursor),
                    fallback.isEmpty() ? width : PlayerListFrame.boundedWidth(this.fallback.cursor),
                    this.images,
                    layers
            );
        }
    }

    private static final class Label {
        private final StringBuilder text = new StringBuilder();
        private double cursor;
        private double offset;

        private void append(String text, double start, double end) {
            this.pad(start + this.offset);
            this.text.append(text);
            this.cursor += end - start;
            // 只在写入原生文字后校正与 Java 光标的差值，后续图片仍能通过负间距叠在文字上。
            this.offset = this.cursor - end;
        }

        private void pad(double position) {
            // 图片使用独立坐标。到下段文字再补间距，让负间距可以抵消前一张图的占位。
            double target = Math.min(position, PlayerListOverlays.POSITION_BIAS);
            int width = Math.clamp(Math.round(target - this.cursor), 0, PlayerListOverlays.POSITION_BIAS);
            if (width > 1) {
                this.text.append("§r");
                ContainerTitleLayout.appendSpacers(this.text, width);
                this.cursor += width;
            }
        }

        private String finish(double end) {
            this.pad(Math.ceil(end + this.offset));
            if (!this.text.isEmpty()) {
                this.text.append("§r");
            }
            return this.text.toString();
        }
    }
}
