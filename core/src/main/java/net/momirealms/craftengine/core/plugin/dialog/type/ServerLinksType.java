package net.momirealms.craftengine.core.plugin.dialog.type;

import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

public record ServerLinksType(@Nullable ActionButton exitAction, int columns, int buttonWidth) implements DialogType {

    public ServerLinksType {
        DialogWriter.checkColumns(columns);
        DialogWriter.checkWidth(buttonWidth);
    }

    @NotNull
    public static ServerLinksType create() {
        return new ServerLinksType(null, 2, 150);
    }

    @NotNull
    public static ServerLinksType create(@Nullable ActionButton exitAction, int columns, int buttonWidth) {
        return new ServerLinksType(exitAction, columns, buttonWidth);
    }

    @Override
    public boolean hasCallbacks() {
        return this.exitAction != null && this.exitAction.hasCallback();
    }

    @Override
    public void write(DialogWriter out, DialogBase base) throws IOException {
        base.write(out, "server_links");
        out.columns(this.columns, this.exitAction, base);
        out.buttonWidth(this.buttonWidth);
    }
}
