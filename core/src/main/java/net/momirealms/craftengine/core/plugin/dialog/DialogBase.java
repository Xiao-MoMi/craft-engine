package net.momirealms.craftengine.core.plugin.dialog;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.util.Index;
import net.momirealms.craftengine.core.plugin.dialog.body.DialogBody;
import net.momirealms.craftengine.core.plugin.dialog.input.DialogInput;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import net.momirealms.craftengine.core.plugin.dialog.internal.IndexedDialogInputs;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

public final class DialogBase {
    private final Component title;
    @Nullable
    private final Component externalTitle;
    private final boolean canCloseWithEscape;
    private final boolean pause;
    private final AfterAction afterAction;
    private final List<DialogBody> body;
    private final List<DialogInput<?>> inputs;

    private DialogBase(
            Component title,
            @Nullable Component externalTitle,
            boolean canCloseWithEscape,
            boolean pause,
            AfterAction afterAction,
            List<? extends DialogBody> body,
            List<? extends DialogInput<?>> inputs
    ) {
        if (pause && afterAction == AfterAction.NONE) {
            throw new IllegalArgumentException("AfterAction.NONE requires pause(false)");
        }
        this.title = Objects.requireNonNull(title, "title");
        this.externalTitle = externalTitle;
        this.canCloseWithEscape = canCloseWithEscape;
        this.pause = pause;
        this.afterAction = Objects.requireNonNull(afterAction, "afterAction");
        this.body = List.copyOf(body);
        this.inputs = IndexedDialogInputs.copyOf(inputs);
        DialogInput.checkSize(this.inputs);
    }

    @NotNull
    public static DialogBase create(Component title) {
        return create(title, List.of(), List.of());
    }

    @NotNull
    public static DialogBase create(Component title, List<? extends DialogBody> body) {
        return create(title, body, List.of());
    }

    @NotNull
    public static DialogBase create(Component title, List<? extends DialogBody> body, List<? extends DialogInput<?>> inputs) {
        return create(
                title,
                null,
                true,
                true,
                AfterAction.CLOSE,
                body,
                inputs
        );
    }

    @NotNull
    public static DialogBase create(
            Component title,
            @Nullable Component externalTitle,
            boolean canCloseWithEscape,
            boolean pause,
            AfterAction afterAction,
            List<? extends DialogBody> body,
            List<? extends DialogInput<?>> inputs
    ) {
        return new DialogBase(
                title,
                externalTitle,
                canCloseWithEscape,
                pause,
                afterAction,
                body,
                inputs
        );
    }

    public static Builder builder(Component title) {
        return new Builder(title);
    }

    public Component title() {
        return this.title;
    }

    @Nullable
    public Component externalTitle() {
        return this.externalTitle;
    }

    public boolean canCloseWithEscape() {
        return this.canCloseWithEscape;
    }

    public boolean pause() {
        return this.pause;
    }

    public AfterAction afterAction() {
        return this.afterAction;
    }

    public List<DialogBody> body() {
        return this.body;
    }

    public List<DialogInput<?>> inputs() {
        return this.inputs;
    }

    @ApiStatus.Internal
    public void write(DialogWriter out, String type) throws IOException {
        out.string("type", type);
        out.component("title", this.title);
        if (this.externalTitle != null) {
            out.component("external_title", this.externalTitle);
        }
        if (!this.canCloseWithEscape) {
            out.bool("can_close_with_escape", false);
        }
        if (!this.pause) {
            out.bool("pause", false);
        }
        if (this.afterAction != AfterAction.CLOSE) {
            out.string("after_action", this.afterAction.id);
        }
        if (!this.body.isEmpty()) {
            if (this.body.size() == 1) {
                out.compound("body");
            } else {
                out.list("body", this.body.size());
            }
            for (DialogBody element : this.body) {
                element.write(out);
                out.end();
            }
        }
        if (!this.inputs.isEmpty()) {
            out.list("inputs", this.inputs.size());
            for (DialogInput<?> input : this.inputs) {
                input.write(out);
                out.end();
            }
        }
    }

    public enum AfterAction {
        CLOSE("close"),
        NONE("none"),
        WAIT_FOR_RESPONSE("wait_for_response");

        public static final Index<String, AfterAction> NAMES = Index.create(AfterAction.class, action -> action.id);
        private final String id;

        AfterAction(String id) {
            this.id = id;
        }
    }

    public static final class Builder {
        private final Component title;
        @Nullable
        private Component externalTitle;
        private boolean canCloseWithEscape = true;
        private boolean pause = true;
        private AfterAction afterAction = AfterAction.CLOSE;
        private List<? extends DialogBody> body = List.of();
        private List<? extends DialogInput<?>> inputs = List.of();

        private Builder(Component title) {
            this.title = Objects.requireNonNull(title, "title");
        }

        public Builder externalTitle(@Nullable Component externalTitle) {
            this.externalTitle = externalTitle;
            return this;
        }

        public Builder canCloseWithEscape(boolean canCloseWithEscape) {
            this.canCloseWithEscape = canCloseWithEscape;
            return this;
        }

        public Builder pause(boolean pause) {
            this.pause = pause;
            return this;
        }

        public Builder afterAction(AfterAction afterAction) {
            this.afterAction = Objects.requireNonNull(afterAction, "afterAction");
            return this;
        }

        public Builder body(List<? extends DialogBody> body) {
            this.body = body;
            return this;
        }

        public Builder inputs(List<? extends DialogInput<?>> inputs) {
            this.inputs = inputs;
            return this;
        }

        public DialogBase build() {
            return DialogBase.create(
                    this.title,
                    this.externalTitle,
                    this.canCloseWithEscape,
                    this.pause,
                    this.afterAction,
                    this.body,
                    this.inputs
            );
        }
    }
}
