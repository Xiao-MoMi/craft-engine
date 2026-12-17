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

import java.util.*;

final class PlayerListFormatter {
    private static final String DEFAULT_FONT = "minecraft:default";
    private final GeyserGlyphData glyphs;
    private final Map<String, TeamText> teams = new HashMap<>();

    PlayerListFormatter(GeyserGlyphData glyphs) {
        this.glyphs = glyphs;
    }

    void clear() {
        this.teams.clear();
    }

    void updateTeam(ClientboundSetPlayerTeamPacket packet) {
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
        if (!this.glyphs.layout().hasMenuImage(parts, false)) {
            return null;
        }
        List<PlayerListText.Line> lines = new ArrayList<>(1);
        LineBuilder line = new LineBuilder(locale);
        for (GuiTitlePart part : parts) {
            FontData.Font font = this.glyphs.font(part.font());
            boolean bold = (part.decorations() & 2) != 0;
            int baseline = this.glyphs.verticalOffset(part.font());
            for (int index = 0; index < part.text().length();) {
                int code = part.text().codePointAt(index);
                index += Character.charCount(code);
                if (code == '\n' && banner) {
                    line.flush(part);
                    lines.add(line.finish());
                    line = new LineBuilder(locale);
                    continue;
                }
                if (code == '\n') {
                    code = ' ';
                }
                String image = this.glyphs.image(part.font(), code);
                FontGlyph glyph = font.glyph(code);
                float advance = font.advance(code, bold);
                if (image != null) {
                    line.flush(part);
                    line.image(part, image, baseline, glyph, code);
                } else if (glyph != null && !glyph.visible()) {
                    line.flush(part);
                } else {
                    if (line.run.isEmpty()) {
                        line.start = line.cursor;
                    }
                    line.run.appendCodePoint(glyph == null ? code : glyph.character(code));
                }
                line.cursor += advance;
            }
            line.flush(part);
        }
        lines.add(line.finish());
        return new PlayerListText("", lines);
    }

    private record TeamText(Object prefix, Object suffix, int color) {
    }

    private static final class LineBuilder {
        private final String locale;
        private final List<PlayerListText.Image> images = new ArrayList<>();
        private final StringBuilder run = new StringBuilder();
        private final Label label = new Label();
        private final Label fallback = new Label();
        private double start;
        private double cursor;

        private LineBuilder(String locale) {
            this.locale = locale;
        }

        private void flush(GuiTitlePart part) {
            if (this.run.isEmpty()) {
                return;
            }
            String text = GeyserTextParts.serializePart(part, this.run.toString(), this.locale);
            this.label.append(text, this.start, this.cursor);
            this.fallback.append(text, this.start, this.cursor);
            this.run.setLength(0);
        }

        private void image(GuiTitlePart part, String descriptor, int baseline, @Nullable FontGlyph glyph, int code) {
            int ascent = GuiGlyphImage.ascent(descriptor);
            this.images.add(new PlayerListText.Image((int) Math.rint(this.cursor * 2), 7 - ascent - baseline, descriptor));
            if (glyph != null && glyph.usesAtlas(code)) {
                String mapped = Character.toString(glyph.character(code));
                String text = GeyserTextParts.serializePart(part, mapped, this.locale);
                this.fallback.append(text, this.cursor, this.cursor + glyph.renderedAdvance() + ((part.decorations() & 2) == 0 ? 0 : 1));
            }
        }

        private PlayerListText.Line finish() {
            int width = Math.max(0, (int) Math.ceil(this.cursor));
            return new PlayerListText.Line(this.label.finish(width), this.fallback.finish(width), width, this.images);
        }
    }

    private static final class Label {
        private final StringBuilder text = new StringBuilder();
        private double cursor;

        private void append(String text, double start, double end) {
            this.pad(start);
            this.text.append(text);
            this.cursor = end;
        }

        private void pad(double position) {
            // 图片使用独立坐标。到下段文字再补间距，让负间距可以抵消前一张图的占位。
            int width = (int) Math.round(position - this.cursor);
            if (width > 1) {
                this.text.append("§r");
                ContainerTitleLayout.appendSpacers(this.text, Math.min(width, PlayerListImages.POSITION_BIAS));
            }
        }

        private String finish(int width) {
            this.pad(width);
            if (!this.text.isEmpty()) {
                this.text.append("§r");
            }
            return this.text.toString();
        }
    }
}
