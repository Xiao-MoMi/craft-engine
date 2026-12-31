package net.momirealms.craftengine.core.plugin.dialog.input;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.sparrow.nbt.ByteTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public final class BooleanInput extends DialogInput<Boolean> {
    private final boolean initial;
    private final String onTrue;
    private final String onFalse;

    private BooleanInput(String key, Component label, boolean initial, String onTrue, String onFalse) {
        super(key, label, 1, 9);
        this.initial = initial;
        this.onTrue = Objects.requireNonNull(onTrue);
        this.onFalse = Objects.requireNonNull(onFalse);
    }

    @NotNull
    public static BooleanInput create(String key, Component label) {
        return create(key, label, false);
    }

    @NotNull
    public static BooleanInput create(String key, Component label, boolean initial) {
        return create(key, label, initial, "true", "false");
    }

    @NotNull
    public static BooleanInput create(String key, Component label, boolean initial, String onTrue, String onFalse) {
        return new BooleanInput(key, label, initial, onTrue, onFalse);
    }

    public boolean initial() {
        return this.initial;
    }

    public String onTrue() {
        return this.onTrue;
    }

    public String onFalse() {
        return this.onFalse;
    }

    @Override
    @ApiStatus.Internal
    public void write(DialogWriter out) throws IOException {
        super.writeCommon(out, "boolean", DEFAULT_WIDTH, true);
        if (this.initial) {
            out.bool("initial", true);
        }
        if (!this.onTrue.equals("true")) {
            out.string("on_true", this.onTrue);
        }
        if (!this.onFalse.equals("false")) {
            out.string("on_false", this.onFalse);
        }
    }

    @Override
    @ApiStatus.Internal
    @Nullable
    public Boolean read(@Nullable Tag tag) {
        if (!(tag instanceof ByteTag value)) {
            return null;
        }
        return switch (value.value()) {
            case 0 -> Boolean.FALSE;
            case 1 -> Boolean.TRUE;
            default -> null;
        };
    }

    public static final class Builder {
        private final String key;
        private final Component label;
        private boolean initial;
        private String onTrue = "true";
        private String onFalse = "false";

        Builder(String key, Component label) {
            this.key = key;
            this.label = Objects.requireNonNull(label);
        }

        @NotNull
        public Builder initial(boolean initial) {
            this.initial = initial;
            return this;
        }

        @NotNull
        public Builder onTrue(String onTrue) {
            this.onTrue = Objects.requireNonNull(onTrue);
            return this;
        }

        @NotNull
        public Builder onFalse(String onFalse) {
            this.onFalse = Objects.requireNonNull(onFalse);
            return this;
        }

        @NotNull
        public BooleanInput build() {
            return create(this.key, this.label, this.initial, this.onTrue, this.onFalse);
        }
    }
}
