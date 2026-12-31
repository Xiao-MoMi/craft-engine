package net.momirealms.craftengine.core.plugin.dialog.input;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.sparrow.nbt.FloatTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public final class NumberRangeInput extends DialogInput<Float> {
    private static final String DEFAULT_LABEL_FORMAT = "options.generic_value";
    private final int width;
    private final String labelFormat;
    private final float start;
    private final float end;
    @Nullable
    private final Float initial;
    @Nullable
    private final Float step;

    private NumberRangeInput(
            String key,
            int width,
            Component label,
            String labelFormat,
            float start,
            float end,
            @Nullable Float initial,
            @Nullable Float step
    ) {
        super(key, label, 4, 12);
        this.width = width;
        this.labelFormat = labelFormat;
        this.start = start;
        this.end = end;
        this.initial = initial;
        this.step = step;
        if (!Float.isFinite(this.initialValue())) {
            throw new IllegalArgumentException("Slider initial value must be finite");
        }
    }

    @NotNull
    public static NumberRangeInput create(String key, Component label, float start, float end) {
        return create(
                key,
                DEFAULT_WIDTH,
                label,
                DEFAULT_LABEL_FORMAT,
                start,
                end,
                null,
                null
        );
    }

    @NotNull
    public static NumberRangeInput create(
            String key,
            int width,
            Component label,
            String labelFormat,
            float start,
            float end,
            @Nullable Float initial,
            @Nullable Float step
    ) {
        checkRange(start, end);
        return new NumberRangeInput(
                key,
                DialogWriter.checkWidth(width),
                label,
                Objects.requireNonNull(labelFormat),
                start,
                end,
                checkInitial(initial, start, end),
                checkStep(step)
        );
    }

    private static void checkRange(float start, float end) {
        if (!Float.isFinite(end - start)) {
            throw new IllegalArgumentException("Slider range must be finite");
        }
    }

    @Nullable
    private static Float checkInitial(@Nullable Float initial, float start, float end) {
        if (initial != null && (!Float.isFinite(initial) || initial < Math.min(start, end) || initial > Math.max(start, end))) {
            throw new IllegalArgumentException("Slider initial value must be within its range");
        }
        return initial;
    }

    @Nullable
    private static Float checkStep(@Nullable Float step) {
        if (step != null && (!Float.isFinite(step) || step <= 0)) {
            throw new IllegalArgumentException("Slider step must be finite and positive");
        }
        return step;
    }

    private float initialValue() {
        return this.initial == null ? (this.start + this.end) / 2 : this.initial;
    }

    public int width() {
        return this.width;
    }

    public String labelFormat() {
        return this.labelFormat;
    }

    public float start() {
        return this.start;
    }

    public float end() {
        return this.end;
    }

    @Nullable
    public Float initial() {
        return this.initial;
    }

    @Nullable
    public Float step() {
        return this.step;
    }

    @Override
    @ApiStatus.Internal
    public void write(DialogWriter out) throws IOException {
        super.writeCommon(out, "number_range", this.width, true);
        if (!this.labelFormat.equals(DEFAULT_LABEL_FORMAT)) {
            out.string("label_format", this.labelFormat);
        }
        out.number("start", this.start);
        out.number("end", this.end);
        if (this.initial != null) {
            out.number("initial", this.initial);
        }
        if (this.step != null) {
            out.number("step", this.step);
        }
    }

    @Override
    @ApiStatus.Internal
    @Nullable
    public Float read(@Nullable Tag tag) {
        if (!(tag instanceof FloatTag number)) {
            return null;
        }
        float value = number.value();
        if (!Float.isFinite(value)) {
            return null;
        }
        if (this.step != null) {
            // Vanilla rounds the offset from the initial value, even on a reversed slider.
            float initial = this.initialValue();
            float step = this.step;
            float steps = Math.round((value - initial) / step);
            float offset = steps * step;
            float expected = initial + offset;
            float precision = Math.max(Math.ulp(value), Math.ulp(offset));
            float tolerance = Math.min(precision, step * 0.0001f);
            if (Math.abs(value - expected) > tolerance) {
                // Reversing the client's float rounding can select the adjacent tick.
                float adjacent = steps + (value < expected ? -1 : 1);
                if (initial + adjacent * step != value) {
                    return null;
                }
            }
        }
        if (value < Math.min(this.start, this.end) || value > Math.max(this.start, this.end)) {
            // Vanilla can round the rightmost tick just past the endpoint in either direction.
            boolean atEnd = this.step == null ? value == this.start + (this.end - this.start) : (value - this.start) / (this.end - this.start) == 1;
            return atEnd ? this.end : null;
        }
        return value;
    }

    public static final class Builder {
        private final String key;
        private final Component label;
        private final float start;
        private final float end;
        private int width = DEFAULT_WIDTH;
        private String labelFormat = DEFAULT_LABEL_FORMAT;
        @Nullable
        private Float initial;
        @Nullable
        private Float step;

        Builder(String key, Component label, float start, float end) {
            this.key = key;
            this.label = Objects.requireNonNull(label);
            checkRange(start, end);
            this.start = start;
            this.end = end;
        }

        @NotNull
        public Builder width(int width) {
            this.width = DialogWriter.checkWidth(width);
            return this;
        }

        @NotNull
        public Builder labelFormat(String labelFormat) {
            this.labelFormat = Objects.requireNonNull(labelFormat);
            return this;
        }

        @NotNull
        public Builder initial(@Nullable Float initial) {
            this.initial = checkInitial(initial, this.start, this.end);
            return this;
        }

        @NotNull
        public Builder step(@Nullable Float step) {
            this.step = checkStep(step);
            return this;
        }

        @NotNull
        public NumberRangeInput build() {
            return new NumberRangeInput(
                    this.key,
                    this.width,
                    this.label,
                    this.labelFormat,
                    this.start,
                    this.end,
                    this.initial,
                    this.step
            );
        }
    }
}
