package net.momirealms.craftengine.core.plugin.dialog.type;

import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Objects;

public record ConfirmationType(ActionButton yesButton, ActionButton noButton) implements DialogType {

    public ConfirmationType {
        Objects.requireNonNull(yesButton, "yesButton");
        Objects.requireNonNull(noButton, "noButton");
    }

    @NotNull
    public static ConfirmationType create(ActionButton yesButton, ActionButton noButton) {
        return new ConfirmationType(yesButton, noButton);
    }

    @Override
    public boolean hasCallbacks() {
        return this.yesButton.hasCallback() || this.noButton.hasCallback();
    }

    @Override
    public void write(DialogWriter out, DialogBase base) throws IOException {
        base.write(out, "confirmation");
        out.button("yes", this.yesButton, base);
        out.button("no", this.noButton, base);
    }
}
