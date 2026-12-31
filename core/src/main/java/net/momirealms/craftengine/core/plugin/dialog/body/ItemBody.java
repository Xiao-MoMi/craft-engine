package net.momirealms.craftengine.core.plugin.dialog.body;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public record ItemBody(
        Item item,
        @Nullable PlainMessage description,
        boolean showDecorations,
        boolean showTooltip,
        int width,
        int height
) implements DialogBody {

    public ItemBody {
        item = Objects.requireNonNull(item, "item").copy();
        checkSize(width);
        checkSize(height);
    }

    @NotNull
    public static ItemBody create(Item item) {
        return create(item, null);
    }

    @NotNull
    public static ItemBody create(Item item, @Nullable PlainMessage description) {
        return new ItemBody(
                item,
                description,
                true,
                true,
                16,
                16
        );
    }

    @NotNull
    public static ItemBody create(
            Item item,
            @Nullable PlainMessage description,
            boolean showDecorations,
            boolean showTooltip,
            int width,
            int height
    ) {
        return new ItemBody(
                item,
                description,
                showDecorations,
                showTooltip,
                width,
                height
        );
    }

    @Override
    public Item item() {
        return this.item.copy();
    }

    private static int checkSize(int size) {
        if (size < 1 || size > 256) {
            throw new IllegalArgumentException("Item dimensions must be between 1 and 256");
        }
        return size;
    }

    @Override
    public void write(DialogWriter out) throws IOException {
        out.string("type", "item");
        out.item("item", this.item);
        if (this.description != null) {
            out.compound("description");
            this.description.writeContents(out);
            out.end();
        }
        if (!this.showDecorations) {
            out.bool("show_decorations", false);
        }
        if (!this.showTooltip) {
            out.bool("show_tooltip", false);
        }
        if (this.width != 16) {
            out.integer("width", this.width);
        }
        if (this.height != 16) {
            out.integer("height", this.height);
        }
    }

    public static final class Builder {
        private final Item item;
        @Nullable
        private PlainMessage description;
        private boolean showDecorations = true;
        private boolean showTooltip = true;
        private int width = 16;
        private int height = 16;

        Builder(Item item) {
            this.item = Objects.requireNonNull(item, "item");
        }

        @NotNull
        public Builder description(@Nullable PlainMessage description) {
            this.description = description;
            return this;
        }

        @NotNull
        public Builder showDecorations(boolean showDecorations) {
            this.showDecorations = showDecorations;
            return this;
        }

        @NotNull
        public Builder showTooltip(boolean showTooltip) {
            this.showTooltip = showTooltip;
            return this;
        }

        @NotNull
        public Builder width(int width) {
            this.width = checkSize(width);
            return this;
        }

        @NotNull
        public Builder height(int height) {
            this.height = checkSize(height);
            return this;
        }

        @NotNull
        public ItemBody build() {
            return new ItemBody(
                    this.item,
                    this.description,
                    this.showDecorations,
                    this.showTooltip,
                    this.width,
                    this.height
            );
        }
    }
}
