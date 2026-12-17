package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import com.google.common.base.Utf8;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.momirealms.craftengine.bedrock.text.BetterHudFrame;
import net.momirealms.craftengine.bedrock.text.ContainerTitleCodec;
import net.momirealms.craftengine.bukkit.compatibility.betterhud.BetterHudLayout.*;
import net.momirealms.sparrow.message.MiniMessage;
import net.momirealms.sparrow.message.tag.Tag;
import net.momirealms.sparrow.message.tag.resolver.TagResolver;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

record BetterHudText(
        Align align,
        Legacy legacy,
        @Nullable NumberFormatter numbers,
        IntUnaryOperator advance,
        Options options,
        Map<Integer, Icon> icons,
        MiniMessage parser
) {
    private static final int SPACE = 0xD0000;
    private static final int MAX_SHIFT = BetterHudFrame.BIAS - 1;
    private static final Tag EMPTY = Tag.selfClosingInserting(Component.empty());
    private static final TagResolver SHIFT = TagResolver.resolver(Set.of("space", "shift"), (queue, context) -> {
        if (!queue.hasNext()) {
            return EMPTY;
        }
        try {
            int pixels = Integer.parseInt(queue.pop().value());
            return glyph(SPACE + Math.clamp(pixels, -MAX_SHIFT, MAX_SHIFT));
        } catch (NumberFormatException ignored) {
            return EMPTY;
        }
    });

    enum Legacy {
        NONE, SECTION, AMPERSAND, BOTH
    }

    record Options(
            Align lineAlign,
            int lines,
            int split,
            int lineWidth,
            boolean force,
            int space,
            int inline,
            @Nullable Background background
    ) {
    }

    record Icon(Picture image, int y) {
    }

    record Background(Picture left, Picture body, Picture right, int x, int y) {
    }

    static MiniMessage parser(Map<String, Integer> codes) {
        TagResolver images = TagResolver.resolver(Set.of("img", "image"), (queue, context) -> {
            Integer code = queue.hasNext() ? codes.get(queue.pop().value()) : null;
            return code == null ? EMPTY : glyph(code);
        });
        return MiniMessage.builder().tags(TagResolver.resolver(TagResolver.standard(), SHIFT, images)).build();
    }

    private static Tag glyph(int code) {
        return Tag.selfClosingInserting(Component.text(Character.toString(code)));
    }

    private static String format(String raw, int color, Legacy legacy, MiniMessage parser) {
        boolean tags = raw.indexOf('<') >= 0;
        boolean section = raw.indexOf('§') >= 0;
        boolean ampersand = raw.indexOf('&') >= 0 && (legacy == Legacy.BOTH || legacy == Legacy.AMPERSAND);
        if (!tags && !ampersand && !section && color == 0xffffff) {
            return raw;
        }
        // 先解析旧色码，再逐段解析 MiniMessage。未启用的 § 仍可能来自占位符，不能原样送入 MiniMessage。
        Component result;
        if (legacy == Legacy.BOTH && (ampersand || section)) {
            result = LegacyComponentSerializer.legacySection().deserialize(raw.replace('&', '§'));
        } else if (ampersand) {
            result = LegacyComponentSerializer.legacyAmpersand().deserialize(raw);
        } else if (legacy == Legacy.SECTION && section) {
            result = LegacyComponentSerializer.legacySection().deserialize(raw);
        } else {
            if (!tags && color == 0xffffff) {
                return raw;
            }
            if (tags && !section) {
                result = parser.deserialize(raw);
                tags = false;
            } else {
                result = Component.text(raw);
            }
        }
        if (tags) {
            result = result.replaceText(builder -> builder.match("[^§\\r\\n]+").replacement((match, original) ->
                    parser.deserialize(match.group())));
        }
        if (color != 0xffffff) {
            result = result.colorIfAbsent(TextColor.color(color));
        }
        return LegacyComponentSerializer.legacySection().serialize(result);
    }

    Content prepare(String raw, int color, @Nullable Content previous) {
        if (raw.length() > BetterHudFrame.MAX_BYTES) {
            throw new IllegalArgumentException("Text exceeds the BetterHud frame size");
        }
        String text = format(raw, color, this.legacy, this.parser);
        if (this.numbers != null) {
            text = this.numbers.apply(text);
        }
        if (text.length() > BetterHudFrame.MAX_BYTES) {
            throw new IllegalArgumentException("Formatted text exceeds the BetterHud frame size");
        }
        if (this.options.lines == 1 && this.options.background == null && this.options.inline == 0 && !this.options.force) {
            int end = text.indexOf('\n');
            if (end >= 0) {
                text = text.substring(0, end);
            }
            Label label = previous instanceof Label old ? old : new Label(this.align);
            label.set(text, this.measure(text));
            return label;
        }
        return this.split(text);
    }

    private int measure(String text) {
        int style = 0;
        int width = 0;
        for (int i = 0; i < text.length();) {
            int code = text.codePointAt(i);
            i += Character.charCount(code);
            if (code == '§' && i < text.length()) {
                style = style(style, text.charAt(i++));
            } else {
                width += this.width(code, style, null);
            }
        }
        return width;
    }

    private static int style(int style, char code) {
        return switch (code) {
            case 'l' -> style | 1;
            case 'o' -> style | 2;
            case 'k', 'm', 'n' -> style;
            default -> 0;
        };
    }

    private int width(int code, int style, @Nullable Icon icon) {
        int type = Character.getType(code);
        if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK) {
            return 0;
        }
        int extra = Integer.bitCount(style);
        int base = icon != null ? icon.image.width() + 1 : this.advance.applyAsInt(code);
        return base + extra + (this.options.space == 0 ? 0 : this.options.space + extra);
    }

    private static final class Label implements Content {
        private final Align align;
        private int width;
        private int bytes;
        private String value;

        private Label(Align align) {
            this.align = align;
        }

        private void set(String text, int width) {
            this.width = width;
            this.bytes = ContainerTitleCodec.utf8Length(text, 0);
            this.value = text;
        }

        @Override
        public void draw(
                BetterHudFrame frame,
                int slot,
                int x,
                int y,
                Align align,
                int width,
                Scale scale,
                Offset offset
        ) {
            if (this.bytes > frame.remainingBytes()) {
                throw new IllegalArgumentException("Text exceeds the remaining BetterHud frame budget");
            }
            int left = align.shift(width - this.width) - this.align.shift(this.width);
            frame.text(slot, x + scale.positionX(left, offset), y, this.value, this.bytes);
        }
    }

    private Content split(String text) {
        List<Line> lines = new ArrayList<>();
        Line line = new Line();
        StringBuilder label = new StringBuilder();
        StringBuilder codes = new StringBuilder();
        int style = 0;
        int start = 0;
        int inline = 0;
        int max = 0;
        for (int i = 0; i < text.length();) {
            int code = text.codePointAt(i);
            i += Character.charCount(code);
            if (code == '§' && i < text.length()) {
                char format = text.charAt(i++);
                style = style(style, format);
                if ("klmno".indexOf(format) < 0) {
                    codes.setLength(0);
                }
                if (label.isEmpty()) {
                    start = line.width;
                }
                label.append('§').append(format);
                codes.append('§').append(format);
                continue;
            }
            Icon icon = code > 0xFFFF ? this.icons.get(code) : null;
            boolean shift = Math.abs(code - SPACE) <= MAX_SHIFT;
            if (icon != null || shift || code == '\n') {
                line.flush(start, label);
                if (icon != null || shift) {
                    if (++inline > this.options.inline) {
                        throw new IllegalArgumentException("Inline content exceeds " + this.options.inline + " reserved positions");
                    }
                    if (icon != null) {
                        line.parts.add(new Part(line.width, null, 0, icon));
                        line.width += this.width(code, style, icon);
                    } else {
                        line.width += code - SPACE;
                    }
                }
            } else {
                if (label.isEmpty()) {
                    start = line.width;
                    label.append(codes);
                }
                label.appendCodePoint(code);
                line.width += this.width(code, style, null);
            }
            if (code == '\n' || this.options.force || (line.width >= this.options.split &&
                    (code == ' ' || line.width >= Math.round(1.25 * this.options.split)))) {
                line.flush(start, label);
                lines.add(line);
                max = Math.max(max, line.finish(this.options.background));
                if (lines.size() == this.options.lines) {
                    return new Paragraph(lines, max);
                }
                line = new Line();
            }
        }
        line.flush(start, label);
        if (!line.parts.isEmpty()) {
            lines.add(line);
            max = Math.max(max, line.finish(this.options.background));
        }
        return new Paragraph(lines, max);
    }

    private record Part(int x, @Nullable String text, int bytes, @Nullable Icon icon) {
    }

    private static final class Line {
        private final List<Part> parts = new ArrayList<>();
        private int bytes;
        private int width;
        private int total;
        private int fill;

        private void flush(int x, StringBuilder label) {
            if (!label.isEmpty()) {
                int length = Utf8.encodedLength(label);
                this.parts.add(new Part(x, label.toString(), length, null));
                this.bytes += length;
                label.setLength(0);
            }
        }

        private int finish(@Nullable Background background) {
            if (background == null) {
                this.total = this.width;
            } else {
                int step = background.body.width();
                this.fill = Math.max(0, Math.ceilDiv(this.width, step) * step);
                this.total = background.x + background.left.width() + this.fill + background.right.width();
            }
            return this.total;
        }
    }

    private final class Paragraph implements Content {
        private final List<Line> lines;
        private final int width;
        private final int bytes;

        private Paragraph(List<Line> lines, int width) {
            this.lines = lines;
            this.width = width;
            int bytes = 0;
            for (Line line : lines) {
                bytes += line.bytes;
            }
            this.bytes = bytes;
        }

        @Override
        public void draw(
                BetterHudFrame frame,
                int slot,
                int x,
                int y,
                Align group,
                int width,
                Scale scale,
                Offset offset
        ) {
            if (this.bytes > frame.remainingBytes()) {
                throw new IllegalArgumentException("Multiline text exceeds the remaining BetterHud frame budget");
            }
            Options options = BetterHudText.this.options;
            int finalWidth = options.lineAlign == Align.LEFT && !this.lines.isEmpty() ? this.lines.getLast().total : this.width;
            int left = group.shift(width - finalWidth) - BetterHudText.this.align.shift(this.width);
            int image = slot + options.lines + options.inline;
            for (int i = 0; i < this.lines.size(); i++) {
                Line line = this.lines.get(i);
                int base = left + options.lineAlign.shift(this.width - line.total);
                int top = i * options.lineWidth;
                Background background = options.background;
                if (background != null) {
                    int start = base + background.x;
                    int middle = start + background.left.width();
                    int by = y + scale.y(top + background.y);
                    background.left.drawAt(
                            frame,
                            image++,
                            x,
                            by,
                            start,
                            scale,
                            offset
                    );
                    frame.image(
                            image++,
                            x + scale.positionX(middle, offset),
                            by,
                            scale.x(line.fill),
                            scale.y(background.body.height()),
                            offset.texture(background.body.texture())
                    );
                    background.right.drawAt(
                            frame,
                            image++,
                            x,
                            by,
                            middle + line.fill,
                            scale,
                            offset
                    );
                    base += background.left.width() + (line.fill - line.width) / 2;
                }
                for (int j = 0; j < line.parts.size(); j++) {
                    Part part = line.parts.get(j);
                    if (part.icon != null) {
                        part.icon.image.drawAt(
                                frame,
                                image++,
                                x,
                                y + scale.y(top + part.icon.y),
                                base + part.x,
                                scale,
                                offset
                        );
                    } else {
                        frame.text(slot++, x + scale.positionX(base + part.x, offset), y + scale.y(top), part.text, part.bytes);
                    }
                }
            }
        }
    }
}
