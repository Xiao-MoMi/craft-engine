package net.momirealms.craftengine.core.plugin.dialog.type;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Objects;

public record NoticeType(ActionButton action) implements DialogType {
    private static final NoticeType DEFAULT = new NoticeType(ActionButton.create(Component.translatable("gui.ok")));

    public NoticeType {
        Objects.requireNonNull(action, "action");
    }

    @NotNull
    public static NoticeType create() {
        return DEFAULT;
    }

    @NotNull
    public static NoticeType create(ActionButton action) {
        return new NoticeType(action);
    }

    @Override
    public boolean hasCallbacks() {
        return this.action.hasCallback();
    }

    @Override
    public void write(DialogWriter out, DialogBase base) throws IOException {
        base.write(out, "notice");
        out.button("action", this.action, base);
    }
}
