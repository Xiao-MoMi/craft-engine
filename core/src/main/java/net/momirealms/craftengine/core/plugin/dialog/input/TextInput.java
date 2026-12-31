package net.momirealms.craftengine.core.plugin.dialog.input;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public final class TextInput extends DialogInput<String> {
    private static final int DEFAULT_MAX_LENGTH = 32;
    private final int width;
    private final boolean labelVisible;
    private final String initial;
    private final int maxLength;
    @Nullable
    private final MultilineOptions multiline;

    private TextInput(
            String key,
            int width,
            Component label,
            boolean labelVisible,
            String initial,
            int maxLength,
            @Nullable MultilineOptions multiline
    ) {
        super(key, label, 2L + 3L * maxLength, 36L + 2L * maxLength);
        this.width = DialogWriter.checkWidth(width);
        this.labelVisible = labelVisible;
        this.initial = Objects.requireNonNull(initial);
        this.maxLength = checkMaxLength(maxLength);
        this.multiline = multiline;
        if (!this.validText(this.initial)) {
            throw new IllegalArgumentException("Initial text exceeds dialog input limits");
        }
    }

    @NotNull
    public static TextInput create(String key, Component label) {
        return create(key, label, "", DEFAULT_MAX_LENGTH);
    }

    @NotNull
    public static TextInput create(String key, Component label, String initial, int maxLength) {
        return create(
                key,
                DEFAULT_WIDTH,
                label,
                true,
                initial,
                maxLength,
                null
        );
    }

    @NotNull
    public static TextInput create(
            String key,
            int width,
            Component label,
            boolean labelVisible,
            String initial,
            int maxLength,
            @Nullable MultilineOptions multiline
    ) {
        return new TextInput(
                key,
                width,
                label,
                labelVisible,
                initial,
                maxLength,
                multiline
        );
    }

    private static int checkMaxLength(int maxLength) {
        if (maxLength < 1) {
            throw new IllegalArgumentException("Text length must be positive");
        }
        return maxLength;
    }

    public int width() {
        return this.width;
    }

    public boolean labelVisible() {
        return this.labelVisible;
    }

    public String initial() {
        return this.initial;
    }

    public int maxLength() {
        return this.maxLength;
    }

    @Nullable
    public MultilineOptions multiline() {
        return this.multiline;
    }

    @Override
    @ApiStatus.Internal
    public void write(DialogWriter out) throws IOException {
        super.writeCommon(out, "text", this.width, this.labelVisible);
        if (!this.initial.isEmpty()) {
            out.string("initial", this.initial);
        }
        if (this.maxLength != DEFAULT_MAX_LENGTH) {
            out.integer("max_length", this.maxLength);
        }
        if (this.multiline != null) {
            out.compound("multiline");
            if (this.multiline.maxLines != null) {
                out.integer("max_lines", this.multiline.maxLines);
            }
            if (this.multiline.height != null) {
                out.integer("height", this.multiline.height);
            }
            out.end();
        }
    }

    @Override
    @ApiStatus.Internal
    @Nullable
    public String read(@Nullable Tag tag) {
        return tag instanceof StringTag text && this.validText(text.value()) ? text.value() : null;
    }

    private boolean validText(String value) {
        if (value.length() > this.maxLength) {
            return false;
        }
        if (this.multiline != null && this.multiline.maxLines == null) {
            return true;
        }
        int maxLines = this.multiline == null ? 1 : this.multiline.maxLines;
        int lines = 1;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\r' || (c == '\n' && (i == 0 || value.charAt(i - 1) != '\r'))) {
                if (++lines > maxLines) {
                    return false;
                }
            }
        }
        return true;
    }

    public static final class MultilineOptions {
        @Nullable
        private final Integer maxLines;
        @Nullable
        private final Integer height;

        private MultilineOptions(@Nullable Integer maxLines, @Nullable Integer height) {
            if (maxLines != null && maxLines < 1) {
                throw new IllegalArgumentException("Text line limit must be positive");
            }
            if (height != null && (height < 1 || height > 512)) {
                throw new IllegalArgumentException("Text height must be between 1 and 512");
            }
            this.maxLines = maxLines;
            this.height = height;
        }

        @NotNull
        public static MultilineOptions create() {
            return create(null, null);
        }

        @NotNull
        public static MultilineOptions create(@Nullable Integer maxLines, @Nullable Integer height) {
            return new MultilineOptions(maxLines, height);
        }

        @Nullable
        public Integer maxLines() {
            return this.maxLines;
        }

        @Nullable
        public Integer height() {
            return this.height;
        }
    }

    public static final class Builder {
        private final String key;
        private final Component label;
        private int width = DEFAULT_WIDTH;
        private boolean labelVisible = true;
        private String initial = "";
        private int maxLength = DEFAULT_MAX_LENGTH;
        @Nullable
        private MultilineOptions multiline;

        Builder(String key, Component label) {
            this.key = key;
            this.label = Objects.requireNonNull(label);
        }

        @NotNull
        public Builder width(int width) {
            this.width = DialogWriter.checkWidth(width);
            return this;
        }

        @NotNull
        public Builder labelVisible(boolean visible) {
            this.labelVisible = visible;
            return this;
        }

        @NotNull
        public Builder initial(String initial) {
            this.initial = Objects.requireNonNull(initial);
            return this;
        }

        @NotNull
        public Builder maxLength(int maxLength) {
            this.maxLength = checkMaxLength(maxLength);
            return this;
        }

        @NotNull
        public Builder multiline(@Nullable MultilineOptions multiline) {
            this.multiline = multiline;
            return this;
        }

        @NotNull
        public TextInput build() {
            return create(
                    this.key,
                    this.width,
                    this.label,
                    this.labelVisible,
                    this.initial,
                    this.maxLength,
                    this.multiline
            );
        }
    }
}
