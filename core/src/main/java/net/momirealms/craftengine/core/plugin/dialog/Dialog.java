package net.momirealms.craftengine.core.plugin.dialog;

import net.kyori.adventure.text.event.ClickEvent;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogTagWriter;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.craftengine.core.plugin.dialog.type.DialogType;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.adventure.NBTDialog;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public final class Dialog implements NBTDialog {
    private final DialogBase base;
    private final DialogType type;
    private final boolean hasCallbacks;

    private Dialog(DialogBase base, DialogType type) {
        this.base = Objects.requireNonNull(base, "base");
        this.type = Objects.requireNonNull(type, "type");
        this.hasCallbacks = this.type.hasCallbacks();
    }

    public static Dialog create(DialogBase base, DialogType type) {
        return new Dialog(base, type);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static NBTDialog reference(Key key) {
        return NBTDialog.of(new StringTag(key.asString()));
    }

    @NotNull
    @Override
    public CompoundTag tag() {
        if (this.hasCallbacks) {
            throw new IllegalStateException("A dialog with Java callbacks requires asClickEvent(player)");
        }
        return DialogTagWriter.write(this);
    }

    public ClickEvent<?> asClickEvent(Player player) {
        if (this.hasCallbacks) {
            return player.getOrCreateDialogSession().bindLink(this);
        }
        return ClickEvent.showDialog(this);
    }

    public DialogBase base() {
        return this.base;
    }

    public DialogType type() {
        return this.type;
    }

    public Builder toBuilder() {
        return builder()
                .base(this.base)
                .type(this.type);
    }

    @ApiStatus.Internal
    public boolean hasCallbacks() {
        return this.hasCallbacks;
    }

    @ApiStatus.Internal
    public void write(DialogWriter out) throws IOException {
        this.type.write(out, this.base);
    }

    public static final class Builder {
        private DialogBase base;
        private DialogType type;

        private Builder() {
        }

        @Nullable
        public DialogBase base() {
            return this.base;
        }

        @NotNull
        public Builder base(DialogBase base) {
            this.base = Objects.requireNonNull(base, "base");
            return this;
        }

        @Nullable
        public DialogType type() {
            return this.type;
        }

        @NotNull
        public Builder type(DialogType type) {
            this.type = Objects.requireNonNull(type, "type");
            return this;
        }

        public Dialog build() {
            return Dialog.create(this.base, this.type);
        }
    }
}
