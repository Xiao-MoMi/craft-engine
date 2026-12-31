package net.momirealms.craftengine.core.plugin.dialog.type;

import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

public final class DialogListType implements DialogType {
    private final List<Dialog> dialogs;
    private final List<Key> keys;
    @Nullable
    private final ActionButton exitAction;
    private final int columns;
    private final int buttonWidth;

    private DialogListType(List<Dialog> dialogs, List<Key> keys, @Nullable ActionButton exitAction, int columns, int buttonWidth) {
        this.dialogs = dialogs;
        this.keys = keys;
        this.exitAction = exitAction;
        this.columns = DialogWriter.checkColumns(columns);
        this.buttonWidth = DialogWriter.checkWidth(buttonWidth);
    }

    @NotNull
    public static DialogListType create(List<Dialog> dialogs) {
        return create(dialogs, null, 2, 150);
    }

    @NotNull
    public static DialogListType create(List<Dialog> dialogs, @Nullable ActionButton exitAction, int columns, int buttonWidth) {
        return new DialogListType(List.copyOf(dialogs), List.of(), exitAction, columns, buttonWidth);
    }

    @NotNull
    public static DialogListType createKeys(Collection<Key> keys) {
        return createKeys(keys, null, 2, 150);
    }

    @NotNull
    public static DialogListType createKeys(Collection<Key> keys, @Nullable ActionButton exitAction, int columns, int buttonWidth) {
        return new DialogListType(List.of(), List.copyOf(keys), exitAction, columns, buttonWidth);
    }

    public List<Dialog> dialogs() {
        return this.dialogs;
    }

    public List<Key> keys() {
        return this.keys;
    }

    @Nullable
    public ActionButton exitAction() {
        return this.exitAction;
    }

    public int columns() {
        return this.columns;
    }

    public int buttonWidth() {
        return this.buttonWidth;
    }

    @Override
    public boolean hasCallbacks() {
        if (this.exitAction != null && this.exitAction.hasCallback()) {
            return true;
        }
        for (Dialog dialog : this.dialogs) {
            if (dialog.hasCallbacks()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void write(DialogWriter out, DialogBase base) throws IOException {
        base.write(out, "dialog_list");
        out.columns(this.columns, this.exitAction, base);
        out.buttonWidth(this.buttonWidth);
        if (!this.keys.isEmpty()) {
            out.keys("dialogs", this.keys);
            return;
        }
        out.list("dialogs", this.dialogs.size());
        for (Dialog dialog : this.dialogs) {
            dialog.write(out);
            out.end();
        }
    }

    public static final class Builder {
        private final List<Dialog> dialogs;
        private final List<Key> keys;
        @Nullable
        private ActionButton exitAction;
        private int columns = 2;
        private int buttonWidth = 150;

        Builder(List<Dialog> dialogs, List<Key> keys) {
            this.dialogs = dialogs;
            this.keys = keys;
        }

        @NotNull
        public Builder exitAction(@Nullable ActionButton exitAction) {
            this.exitAction = exitAction;
            return this;
        }

        @NotNull
        public Builder columns(int columns) {
            this.columns = DialogWriter.checkColumns(columns);
            return this;
        }

        @NotNull
        public Builder buttonWidth(int buttonWidth) {
            this.buttonWidth = DialogWriter.checkWidth(buttonWidth);
            return this;
        }

        @NotNull
        public DialogListType build() {
            return new DialogListType(this.dialogs, this.keys, this.exitAction, this.columns, this.buttonWidth);
        }
    }
}
