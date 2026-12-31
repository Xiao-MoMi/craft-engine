package net.momirealms.craftengine.core.plugin.dialog.input;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.sparrow.nbt.Tag;
import net.momirealms.sparrow.nbt.util.ByteArrayDataOutput;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UTFDataFormatException;
import java.util.List;
import java.util.Objects;

public abstract sealed class DialogInput<T> permits BooleanInput, NumberRangeInput, SingleOptionInput, TextInput {
    static final int DEFAULT_WIDTH = 200;
    private final String key;
    private final Component label;
    private final long maxEncodedSize;
    private final long maxNbtSize;

    DialogInput(String key, Component label, long encodedSize, long nbtSize) {
        this.key = key;
        this.label = Objects.requireNonNull(label);
        this.maxEncodedSize = 3L + encodedLength(key) + encodedSize;
        this.maxNbtSize = 36L + 28L + 2L * key.length() + nbtSize;
    }

    public static BooleanInput bool(String key, Component label, boolean initial, String onTrue, String onFalse) {
        return BooleanInput.create(key, label, initial, onTrue, onFalse);
    }

    public static BooleanInput.Builder bool(String key, Component label) {
        return new BooleanInput.Builder(key, label);
    }

    public static NumberRangeInput numberRange(
            String key,
            int width,
            Component label,
            String labelFormat,
            float start,
            float end,
            @Nullable Float initial,
            @Nullable Float step
    ) {
        return NumberRangeInput.create(
                key,
                width,
                label,
                labelFormat,
                start,
                end,
                initial,
                step
        );
    }

    public static NumberRangeInput.Builder numberRange(String key, Component label, float start, float end) {
        return new NumberRangeInput.Builder(key, label, start, end);
    }

    public static SingleOptionInput singleOption(String key, int width, List<SingleOptionInput.Entry> entries, Component label, boolean labelVisible) {
        return SingleOptionInput.create(key, width, entries, label, labelVisible);
    }

    public static SingleOptionInput.Builder singleOption(String key, Component label, List<SingleOptionInput.Entry> entries) {
        return new SingleOptionInput.Builder(key, label, entries);
    }

    public static TextInput text(
            String key,
            int width,
            Component label,
            boolean labelVisible,
            String initial,
            int maxLength,
            TextInput.@Nullable MultilineOptions multilineOptions
    ) {
        return TextInput.create(
                key,
                width,
                label,
                labelVisible,
                initial,
                maxLength,
                multilineOptions
        );
    }

    public static TextInput.Builder text(String key, Component label) {
        return new TextInput.Builder(key, label);
    }

    public final String key() {
        return this.key;
    }

    public final Component label() {
        return this.label;
    }

    static int encodedLength(String value) {
        try {
            return ByteArrayDataOutput.modifiedUtfLength(value);
        } catch (UTFDataFormatException e) {
            throw new IllegalArgumentException("Dialog input string exceeds the NBT length limit", e);
        }
    }

    @ApiStatus.Internal
    public static void checkSize(List<DialogInput<?>> inputs) {
        // The custom click packet limits both the wire size and the decoded NBT allocation.
        long encoded = 2;
        long allocated = 48;
        for (DialogInput<?> input : inputs) {
            encoded += input.maxEncodedSize;
            allocated += input.maxNbtSize;
            if (encoded > 65536 || allocated > 32768) {
                throw new IllegalArgumentException("Dialog inputs exceed the custom click payload limit");
            }
        }
    }

    final void writeCommon(DialogWriter out, String type, int width, boolean labelVisible) throws IOException {
        out.string("key", this.key);
        out.string("type", type);
        out.component("label", this.label);
        if (width != DEFAULT_WIDTH) {
            out.integer("width", width);
        }
        if (!labelVisible) {
            out.bool("label_visible", false);
        }
    }

    @ApiStatus.Internal
    public abstract void write(DialogWriter out) throws IOException;

    @ApiStatus.Internal
    @Nullable
    public abstract T read(@Nullable Tag value);
}
