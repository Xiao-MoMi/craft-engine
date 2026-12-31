package net.momirealms.craftengine.core.plugin.dialog.action;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public final class ActionButton {
    private final Component label;
    @Nullable
    private final Component tooltip;
    private final int width;
    @Nullable
    private final DialogAction action;

    private ActionButton(Component label, @Nullable Component tooltip, int width, @Nullable DialogAction action) {
        this.label = Objects.requireNonNull(label, "label");
        this.tooltip = tooltip;
        this.width = DialogWriter.checkWidth(width);
        this.action = action;
    }

    @NotNull
    public static ActionButton create(Component label) {
        return create(label, null);
    }

    @NotNull
    public static ActionButton create(Component label, @Nullable DialogAction action) {
        return create(label, null, 150, action);
    }

    @NotNull
    public static ActionButton create(Component label, @Nullable Component tooltip, int width, @Nullable DialogAction action) {
        return new ActionButton(label, tooltip, width, action);
    }

    public static Builder builder(Component label) {
        return new Builder(label);
    }

    public Component label() {
        return this.label;
    }

    @Nullable
    public Component tooltip() {
        return this.tooltip;
    }

    public int width() {
        return this.width;
    }

    @Nullable
    public DialogAction action() {
        return this.action;
    }

    @ApiStatus.Internal
    public boolean hasCallback() {
        return this.action != null && this.action.hasCallback();
    }

    @ApiStatus.Internal
    public void write(DialogWriter out, DialogBase base) throws IOException {
        out.component("label", this.label);
        if (this.tooltip != null) {
            out.component("tooltip", this.tooltip);
        }
        if (this.width != 150) {
            out.integer("width", this.width);
        }
        if (this.action != null) {
            this.action.write(out, base);
        } else if (base.afterAction() == DialogBase.AfterAction.CLOSE) {
            out.bindAction(null, base);
        }
    }

    public static final class Builder {
        private final Component label;
        @Nullable
        private Component tooltip;
        private int width = 150;
        @Nullable
        private DialogAction action;

        private Builder(Component label) {
            this.label = label;
        }

        @NotNull
        public Builder tooltip(@Nullable Component tooltip) {
            this.tooltip = tooltip;
            return this;
        }

        @NotNull
        public Builder width(int width) {
            this.width = width;
            return this;
        }

        @NotNull
        public Builder action(@Nullable DialogAction action) {
            this.action = action;
            return this;
        }

        @NotNull
        public ActionButton build() {
            return create(this.label, this.tooltip, this.width, this.action);
        }
    }
}
