package net.momirealms.craftengine.core.plugin.dialog.type;

import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

public record MultiActionType(List<ActionButton> actions, @Nullable ActionButton exitAction, int columns) implements DialogType {

    public MultiActionType {
        actions = List.copyOf(checkActions(actions));
        DialogWriter.checkColumns(columns);
    }

    @NotNull
    public static MultiActionType create(List<ActionButton> actions) {
        return new MultiActionType(actions, null, 2);
    }

    @NotNull
    public static MultiActionType create(List<ActionButton> actions, @Nullable ActionButton exitAction, int columns) {
        return new MultiActionType(actions, exitAction, columns);
    }

    private static List<ActionButton> checkActions(List<ActionButton> actions) {
        if (actions.isEmpty()) {
            throw new IllegalArgumentException("A multi-action dialog requires at least one button");
        }
        return actions;
    }

    @Override
    public boolean hasCallbacks() {
        if (this.exitAction != null && this.exitAction.hasCallback()) {
            return true;
        }
        for (ActionButton button : this.actions) {
            if (button.hasCallback()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void write(DialogWriter out, DialogBase base) throws IOException {
        base.write(out, "multi_action");
        out.columns(this.columns, this.exitAction, base);
        out.list("actions", this.actions.size());
        for (ActionButton button : this.actions) {
            button.write(out, base);
            out.end();
        }
    }

    public static final class Builder {
        private final List<ActionButton> actions;
        @Nullable
        private ActionButton exitAction;
        private int columns = 2;

        Builder(List<ActionButton> actions) {
            this.actions = actions;
        }

        public Builder exitAction(@Nullable ActionButton exitAction) {
            this.exitAction = exitAction;
            return this;
        }

        public Builder columns(int columns) {
            this.columns = DialogWriter.checkColumns(columns);
            return this;
        }

        public MultiActionType build() {
            return new MultiActionType(this.actions, this.exitAction, this.columns);
        }
    }
}
