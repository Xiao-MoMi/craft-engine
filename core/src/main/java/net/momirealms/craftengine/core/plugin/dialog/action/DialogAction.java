package net.momirealms.craftengine.core.plugin.dialog.action;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.TagParser;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.Tag;
import net.momirealms.sparrow.nbt.adventure.NBTDialog;
import net.momirealms.sparrow.nbt.adventure.NBTTagHolder;
import net.momirealms.sparrow.nbt.adventure.PlainNBTDialog;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

public abstract sealed class DialogAction {
    private static final Duration DEFAULT_LIFETIME = Duration.ofMinutes(10);

    private DialogAction() {
    }

    public static CommandTemplate commandTemplate(String template) {
        return CommandTemplate.create(template);
    }

    public static StaticAction staticAction(@NotNull ClickEvent<?> value) {
        return StaticAction.create(value);
    }

    public static DialogAction showDialog(@NotNull Dialog dialog) {
        return new ShowDialogAction(dialog, null);
    }

    public static DialogAction showDialog(@NotNull Key key) {
        return new ShowDialogAction(null, key);
    }

    @NotNull
    public static CustomClickAction customClick(@NotNull Key id) {
        return CustomClickAction.create(id);
    }

    public static CustomClickAction customClick(@NotNull Key id, @Nullable BinaryTagHolder additions) {
        return CustomClickAction.create(id, additions);
    }

    public static CustomClickAction customClick(@NotNull DialogCallback callback) {
        return CustomClickAction.create(callback);
    }

    @NotNull
    public static CustomClickAction customClick(@NotNull DialogCallback callback, int uses, @NotNull Duration lifetime) {
        return CustomClickAction.create(callback, uses, lifetime);
    }

    public static CustomClickAction customClick(@NotNull DialogCallback callback, @NotNull ClickCallback.Options options) {
        return CustomClickAction.create(callback, options);
    }

    @Nullable
    private static Tag parse(@Nullable BinaryTagHolder holder) {
        if (holder == null) {
            return null;
        }
        if (holder instanceof NBTTagHolder(Tag tag)) {
            return tag.deepClone();
        }
        try {
            return TagParser.parseTagFully(holder.string());
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("Invalid dialog action NBT", e);
        }
    }

    boolean hasCallback() {
        return false;
    }

    abstract void write(DialogWriter out, DialogBase base) throws IOException;

    public static final class CommandTemplate extends DialogAction {
        private final String template;

        private CommandTemplate(String template) {
            int start = template.indexOf("$(");
            if (start < 0) {
                throw new IllegalArgumentException("A command template requires at least one $(key)");
            }
            while (start >= 0) {
                int end = template.indexOf(')', start + 2);
                if (end < 0) {
                    throw new IllegalArgumentException("Unterminated dialog command variable");
                }
                start = template.indexOf("$(", end + 1);
            }
            this.template = template;
        }

        @NotNull
        public static CommandTemplate create(String template) {
            return new CommandTemplate(template);
        }

        public String template() {
            return this.template;
        }

        @Override
        void write(DialogWriter out, DialogBase base) throws IOException {
            out.stringAction("dynamic/run_command", "template", this.template);
        }
    }

    private static final class ShowDialogAction extends DialogAction {
        @Nullable
        private final Dialog dialog;
        @Nullable
        private final Key key;

        private ShowDialogAction(@Nullable Dialog dialog, @Nullable Key key) {
            this.dialog = dialog;
            this.key = key;
        }

        @Override
        boolean hasCallback() {
            return this.dialog != null && this.dialog.hasCallbacks();
        }

        @Override
        void write(DialogWriter out, DialogBase base) throws IOException {
            out.compound("action");
            out.string("type", "show_dialog");
            if (this.dialog != null) {
                out.dialog(this.dialog);
            } else {
                out.key("dialog", this.key);
            }
            out.end();
        }
    }

    public static final class StaticAction extends DialogAction {
        private final ClickEvent<?> value;
        @Nullable
        private final Tag payload;
        @Nullable
        private final Key dialogKey;

        private StaticAction(ClickEvent<?> value) {
            ClickEvent.Action<?> action = value.action();
            if (!action.readable() && action != ClickEvent.Action.SHOW_DIALOG) {
                throw new IllegalArgumentException("Unsupported dialog click event: " + action.name());
            }
            if (value.payload() instanceof ClickEvent.Payload.Dialog target) {
                if (!(target.dialog() instanceof NBTDialog dialog)) {
                    throw new IllegalArgumentException("Expected an encoded dialog");
                }
                if (!(dialog instanceof PlainNBTDialog)) {
                    this.dialogKey = null;
                    this.payload = null;
                    this.value = value;
                    return;
                }
                Tag tag = dialog.tag();
                if (tag instanceof StringTag key && key.value() != null) {
                    this.dialogKey = Key.of(key.value());
                    this.payload = null;
                    this.value = value;
                } else if (tag instanceof CompoundTag compound && !compound.isEmpty()) {
                    this.dialogKey = null;
                    this.payload = compound.deepClone();
                    this.value = ClickEvent.showDialog(NBTDialog.of(this.payload));
                } else {
                    throw new IllegalArgumentException("Expected a dialog key or a non-empty dialog compound");
                }
                return;
            }
            this.value = value;
            this.dialogKey = null;
            this.payload = value.payload() instanceof ClickEvent.Payload.Custom custom ? parse(custom.nbt()) : null;
        }

        @NotNull
        public static StaticAction create(@NotNull ClickEvent<?> value) {
            return new StaticAction(value);
        }

        public ClickEvent<?> value() {
            if (this.value.action() == ClickEvent.Action.SHOW_DIALOG && this.payload != null) {
                return ClickEvent.showDialog(NBTDialog.of(this.payload.deepClone()));
            }
            return this.value;
        }

        @Override
        boolean hasCallback() {
            return this.value.payload() instanceof ClickEvent.Payload.Dialog target && target.dialog() instanceof Dialog dialog && dialog.hasCallbacks();
        }

        private void writeTarget(DialogWriter out, NBTDialog dialog) throws IOException {
            if (dialog instanceof Dialog inline) {
                out.dialog(inline);
            } else if (this.dialogKey != null) {
                out.key("dialog", this.dialogKey);
            } else {
                Tag tag = dialog.tag();
                if (tag instanceof StringTag key) {
                    out.key("dialog", Key.ofCached(key.value()));
                } else if (tag instanceof CompoundTag compound && !compound.isEmpty()) {
                    out.tag("dialog", compound);
                } else {
                    throw new IllegalArgumentException("Expected a dialog key or a non-empty dialog compound");
                }
            }
        }

        @Override
        void write(DialogWriter out, DialogBase base) throws IOException {
            out.compound("action");
            ClickEvent.Action<?> action = this.value.action();
            out.string("type", action.name());
            switch (this.value.payload()) {
                case ClickEvent.Payload.Text text -> {
                    if (action == ClickEvent.Action.OPEN_URL) {
                        out.string("url", text.value());
                    } else if (action == ClickEvent.Action.COPY_TO_CLIPBOARD) {
                        out.string("value", text.value());
                    } else {
                        out.string("command", text.value());
                    }
                }
                case ClickEvent.Payload.Int page -> out.integer("page", page.integer());
                case ClickEvent.Payload.Custom custom -> {
                    out.string("id", custom.key().asString());
                    if (this.payload != null) {
                        out.tag("payload", this.payload);
                    }
                }
                case ClickEvent.Payload.Dialog target -> this.writeTarget(out, (NBTDialog) target.dialog());
                default -> throw new IllegalArgumentException("Unsupported dialog action: " + action.name());
            }
            out.end();
        }
    }

    public static final class CustomClickAction extends DialogAction {
        private static final Key CALLBACK = Key.ce("dialog/callback");
        private final Key id;
        @Nullable
        private final BinaryTagHolder additions;
        @Nullable
        private final CompoundTag data;
        @Nullable
        private final DialogCallback callback;
        private final int uses;
        private final long lifetimeNanos;

        private CustomClickAction(@NotNull Key id, @Nullable BinaryTagHolder additions) {
            this.id = id;
            Tag data = parse(additions);
            if (data != null && !(data instanceof CompoundTag)) {
                throw new IllegalArgumentException("Dialog additions must be a compound tag");
            }
            this.additions = additions;
            this.data = (CompoundTag) data;
            this.callback = null;
            this.uses = 0;
            this.lifetimeNanos = 0;
        }

        private CustomClickAction(@NotNull DialogCallback callback, int uses, Duration lifetime) {
            if (uses != ClickCallback.UNLIMITED_USES && uses < 1) {
                throw new IllegalArgumentException("Dialog callback uses must be positive or unlimited");
            }
            if (!lifetime.isPositive()) {
                throw new IllegalArgumentException("Dialog callback lifetime must be positive");
            }
            this.id = CALLBACK;
            this.additions = null;
            this.data = null;
            this.callback = callback;
            this.uses = uses;
            this.lifetimeNanos = TimeUnit.NANOSECONDS.convert(lifetime);
        }

        @NotNull
        public static CustomClickAction create(@NotNull Key id) {
            return create(id, null);
        }

        @NotNull
        public static CustomClickAction create(@NotNull Key id, @Nullable BinaryTagHolder additions) {
            return new CustomClickAction(id, additions);
        }

        @NotNull
        public static CustomClickAction create(@NotNull DialogCallback callback) {
            return create(callback, 1, DEFAULT_LIFETIME);
        }

        @NotNull
        public static CustomClickAction create(@NotNull DialogCallback callback, @NotNull ClickCallback.Options options) {
            return create(callback, options.uses(), options.lifetime());
        }

        @NotNull
        public static CustomClickAction create(@NotNull DialogCallback callback, int uses, @NotNull Duration lifetime) {
            return new CustomClickAction(callback, uses, lifetime);
        }

        public Key id() {
            return this.id;
        }

        @Nullable
        public BinaryTagHolder additions() {
            return this.additions;
        }

        @ApiStatus.Internal
        @Nullable
        public DialogCallback callback() {
            return this.callback;
        }

        @ApiStatus.Internal
        public int uses() {
            return this.uses;
        }

        @ApiStatus.Internal
        public long lifetimeNanos() {
            return this.lifetimeNanos;
        }

        @Override
        boolean hasCallback() {
            return this.callback != null;
        }

        @Override
        void write(DialogWriter out, DialogBase base) throws IOException {
            if (this.callback != null) {
                out.bindAction(this, base);
                return;
            }
            out.compound("action");
            out.string("type", "dynamic/custom");
            out.string("id", this.id.asString());
            if (this.data != null) {
                out.tag("additions", this.data);
            }
            out.end();
        }
    }
}
