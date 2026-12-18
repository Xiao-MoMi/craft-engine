package net.momirealms.craftengine.core.font;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.momirealms.craftengine.core.plugin.config.ConfigConstants;
import net.momirealms.craftengine.core.plugin.config.KnownResourceException;
import net.momirealms.craftengine.core.util.CharacterUtils;
import net.momirealms.craftengine.core.util.CollectingConfigReader;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BiFunction;
import java.util.function.ObjIntConsumer;

public final class OffsetFont {
    static final int[] LEGACY_WIDTHS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 32, 48, 64, 128, 256};
    private static final int MAX_WIDTH = 256;
    private static final int LEGACY_STRIDE = 48;
    private static final int FRACTION_DIGITS = 9;
    private static final int MODERN_GLYPHS = MAX_WIDTH + 2 * FRACTION_DIGITS;
    private static final int DECIMAL_CACHE_SIZE = 1024;
    private static final Key DEFAULT_LEGACY_TEXTURE = Key.of("minecraft:font/shift/space_split.png");

    public enum Mode {
        DISABLED, LEGACY, LEGACY_PRECISE, MODERN
    }

    private final Mode mode;
    private final Key font;
    private final Key legacyTexture;
    private final String fontName;
    private final Style style;
    private final String[] negative;
    private final String[] positive;
    private final Component[] integers;
    private final AtomicReferenceArray<Decimal> decimals;
    private final AtomicIntegerArray candidates;

    private record Decimal(int hundredths, TextComponent component) {
    }

    public static OffsetFont read(CollectingConfigReader config) {
        Mode mode = config.getEnum("image.shift.mode", Mode.class, Mode.MODERN);
        Key font = config.getKey("image.shift.font", "minecraft:shift");
        int start = config.read("image.shift.starting-char", value -> {
            int first;
            try {
                String character = CharacterUtils.convertIfUnicode(value.getAsString());
                first = CharacterUtils.charsToCodePoint(character.toCharArray());
            } catch (IllegalArgumentException e) {
                throw new KnownResourceException("argument.parse.failure.char", value.path(), value.getAsString());
            }
            int length = switch (mode) {
                case DISABLED -> 0;
                case LEGACY -> LEGACY_STRIDE + LEGACY_WIDTHS.length;
                case LEGACY_PRECISE -> MAX_WIDTH * 2;
                case MODERN -> MODERN_GLYPHS * 2;
            };
            int last = first + length - 1;
            if (first == 0 || last > Character.MAX_CODE_POINT || (first <= Character.MAX_SURROGATE && last >= Character.MIN_SURROGATE)) {
                throw new KnownResourceException("argument.parse.failure.char", value.path(), value.getAsString());
            }
            return first;
        }, 0xe000);
        if (mode != Mode.LEGACY && mode != Mode.LEGACY_PRECISE) {
            return new OffsetFont(mode, font, start);
        }
        Key texture = config.read("image.shift.legacy-texture", value -> {
            Key path = value.getAsAssetPath();
            if (path.namespace().equals(".") || path.namespace().equals("..")) {
                throw new KnownResourceException(ConfigConstants.PARSE_IDENTIFIER_FAILED, value.path(), value.getAsString());
            }
            for (String segment : path.value().split("/", -1)) {
                if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                    throw new KnownResourceException(ConfigConstants.PARSE_IDENTIFIER_FAILED, value.path(), value.getAsString());
                }
            }
            return path.value().endsWith(".png") ? path : path.withSameNamespace(path.value() + ".png");
        }, DEFAULT_LEGACY_TEXTURE);
        return new OffsetFont(mode, font, start, texture);
    }

    public OffsetFont(Mode mode, Key font, int start) {
        this(mode, font, start, DEFAULT_LEGACY_TEXTURE);
    }

    @SuppressWarnings("all")
    private OffsetFont(Mode mode, Key font, int start, Key legacyTexture) {
        this.mode = mode;
        this.font = font;
        this.legacyTexture = legacyTexture;
        this.fontName = font.asString();
        this.style = Style.empty().font(net.kyori.adventure.key.Key.key(font.namespace(), font.value()));
        this.negative = this.characters(start, 0);
        this.positive = this.characters(start, 1);
        this.decimals = mode == Mode.MODERN ? new AtomicReferenceArray<>(DECIMAL_CACHE_SIZE) : null;
        this.candidates = mode == Mode.MODERN ? new AtomicIntegerArray(DECIMAL_CACHE_SIZE) : null;
        if (mode == Mode.DISABLED) {
            this.integers = new Component[0];
            return;
        }
        this.integers = new Component[2 * MAX_WIDTH + 1];
        this.integers[MAX_WIDTH] = Component.empty();
        for (int width = 1; width <= MAX_WIDTH; width++) {
            this.integers[MAX_WIDTH - width] = Component.text(this.negative[width], this.style);
            this.integers[MAX_WIDTH + width] = Component.text(this.positive[width], this.style);
        }
    }

    private String[] characters(int start, int side) {
        if (this.mode == Mode.DISABLED) {
            return new String[0];
        }
        String[] characters = new String[MAX_WIDTH + (this.mode == Mode.MODERN ? 100 : 1)];
        characters[0] = "";
        if (this.mode == Mode.LEGACY) {
            // Preserve the gap between the two original bitmap ranges and their greedy decomposition.
            int glyph = 0;
            int largest = 0;
            for (int width = 1; width <= MAX_WIDTH; width++) {
                if (width == LEGACY_WIDTHS[glyph]) {
                    characters[width] = Character.toString(start + side * LEGACY_STRIDE + glyph++);
                    largest = width;
                } else {
                    characters[width] = characters[largest] + characters[width - largest];
                }
            }
        } else {
            for (int width = 1; width <= MAX_WIDTH; width++) {
                characters[width] = Character.toString(start + side * MAX_WIDTH + width - 1);
            }
            if (this.mode == Mode.MODERN) {
                this.fillFractions(characters, start + 2 * MAX_WIDTH + side * 2 * FRACTION_DIGITS);
            }
        }
        return characters;
    }

    private void fillFractions(String[] characters, int start) {
        // Index suffixes by hundredths, keeping only the 18 individual digits as pack glyphs.
        for (int digit = 1; digit <= FRACTION_DIGITS; digit++) {
            characters[MAX_WIDTH + digit * 10] = Character.toString(start + digit - 1);
            characters[MAX_WIDTH + digit] = Character.toString(start + FRACTION_DIGITS + digit - 1);
        }
        for (int tens = 10; tens < 100; tens += 10) {
            for (int ones = 1; ones <= FRACTION_DIGITS; ones++) {
                characters[MAX_WIDTH + tens + ones] = characters[MAX_WIDTH + tens] + characters[MAX_WIDTH + ones];
            }
        }
    }

    public Mode mode() {
        return this.mode;
    }

    public Key font() {
        return this.font;
    }

    @Nullable
    public Key legacyTexture() {
        return this.mode == Mode.LEGACY || this.mode == Mode.LEGACY_PRECISE ? this.legacyTexture : null;
    }

    void forEachGlyph(ObjIntConsumer<String> consumer) {
        if (this.mode == Mode.DISABLED) {
            return;
        }
        this.forEachGlyph(this.negative, -1, consumer);
        this.forEachGlyph(this.positive, 1, consumer);
    }

    private void forEachGlyph(String[] characters, int sign, ObjIntConsumer<String> consumer) {
        if (this.mode == Mode.LEGACY) {
            for (int width : LEGACY_WIDTHS) {
                consumer.accept(characters[width], sign * width * 100);
            }
            return;
        }
        for (int width = 1; width <= MAX_WIDTH; width++) {
            consumer.accept(characters[width], sign * width * 100);
        }
        if (this.mode == Mode.MODERN) {
            for (int digit = 1; digit <= FRACTION_DIGITS; digit++) {
                consumer.accept(characters[MAX_WIDTH + digit * 10], sign * digit * 10);
                consumer.accept(characters[MAX_WIDTH + digit], sign * digit);
            }
        }
    }

    public Component createOffset(int offset) {
        if (this.mode == Mode.DISABLED) {
            return Component.empty();
        }
        if (offset >= -MAX_WIDTH && offset <= MAX_WIDTH) {
            return this.integers[MAX_WIDTH + offset];
        }
        return Component.text(this.rawOffset(offset), this.style);
    }

    public Component createOffset(String offset) {
        long hundredths = this.parseHundredths(offset);
        if (hundredths % 100 == 0) {
            return this.createOffset((int) (hundredths / 100));
        }
        TextComponent cached = this.cachedDecimal(hundredths);
        return cached != null ? cached : Component.text(this.rawDecimal(hundredths), this.style);
    }

    public String createOffset(int offset, BiFunction<String, String, String> tagDecorator) {
        String raw = this.rawOffset(offset);
        return raw.isEmpty() ? "" : tagDecorator.apply(raw, this.fontName);
    }

    public String createOffset(String offset, BiFunction<String, String, String> tagDecorator) {
        long hundredths = this.parseHundredths(offset);
        if (hundredths % 100 == 0) {
            return this.createOffset((int) (hundredths / 100), tagDecorator);
        }
        TextComponent cached = this.cachedDecimal(hundredths);
        return tagDecorator.apply(cached != null ? cached.content() : this.rawDecimal(hundredths), this.fontName);
    }

    private long parseHundredths(String value) {
        int point = value.indexOf('.');
        if (point < 0) {
            return Integer.parseInt(value) * 100L;
        }
        int digits = value.length() - point - 1;
        if (this.mode != Mode.MODERN || digits < 1 || digits > 2) {
            throw new NumberFormatException(value);
        }
        long whole = Integer.parseInt(value, 0, point, 10);
        int tens = value.charAt(point + 1) - '0';
        int ones = digits == 2 ? value.charAt(point + 2) - '0' : 0;
        if (tens < 0 || tens > 9 || ones < 0 || ones > 9) {
            throw new NumberFormatException(value);
        }
        int fraction = tens * 10 + ones;
        return whole * 100 + (value.charAt(0) == '-' ? -fraction : fraction);
    }

    @Nullable
    private TextComponent cachedDecimal(long hundredths) {
        if (hundredths < -MAX_WIDTH * 100 || hundredths > MAX_WIDTH * 100) {
            return null;
        }
        int key = (int) hundredths;
        int slot = key & (DECIMAL_CACHE_SIZE - 1);
        Decimal cached = this.decimals.getOpaque(slot);
        if (cached != null && cached.hundredths == key) {
            return cached.component;
        }
        // Admit a value on its second visit so one-off shifts do not displace hot entries.
        if (this.candidates.getOpaque(slot) != key) {
            this.candidates.setOpaque(slot, key);
            return null;
        }
        // Publish the key and immutable component together so a racing replacement only causes a miss.
        TextComponent component = Component.text(this.rawDecimal(key), this.style);
        this.decimals.setOpaque(slot, new Decimal(key, component));
        return component;
    }

    String rawOffset(int offset) {
        if (this.mode == Mode.DISABLED) {
            return "";
        }
        String[] characters = offset < 0 ? this.negative : this.positive;
        long magnitude = Math.abs((long) offset);
        if (magnitude <= MAX_WIDTH) {
            return characters[(int) magnitude];
        }
        return this.largeOffset(characters, magnitude, "");
    }

    private String rawDecimal(long hundredths) {
        String[] characters = hundredths < 0 ? this.negative : this.positive;
        long magnitude = Math.abs(hundredths);
        String suffix = characters[MAX_WIDTH + (int) (magnitude % 100)];
        long whole = magnitude / 100;
        if (whole <= MAX_WIDTH) {
            return whole == 0 ? suffix : characters[(int) whole] + suffix;
        }
        return this.largeOffset(characters, whole, suffix);
    }

    private String largeOffset(String[] characters, long whole, String suffix) {
        String blocks = characters[MAX_WIDTH].repeat((int) (whole / MAX_WIDTH));
        String remainder = characters[(int) (whole % MAX_WIDTH)];
        if (remainder.isEmpty() && suffix.isEmpty()) {
            return blocks;
        }
        return blocks + remainder + suffix;
    }
}
