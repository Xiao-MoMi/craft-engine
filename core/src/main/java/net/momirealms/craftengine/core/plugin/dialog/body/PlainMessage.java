package net.momirealms.craftengine.core.plugin.dialog.body;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Objects;

public record PlainMessage(Component contents, int width) implements DialogBody {

    public PlainMessage {
        Objects.requireNonNull(contents, "contents");
        DialogWriter.checkWidth(width);
    }

    @NotNull
    public static PlainMessage create(Component contents) {
        return new PlainMessage(contents, 200);
    }

    @NotNull
    public static PlainMessage create(Component contents, int width) {
        return new PlainMessage(contents, width);
    }

    @Override
    public void write(DialogWriter out) throws IOException {
        out.string("type", "plain_message");
        this.writeContents(out);
    }

    void writeContents(DialogWriter out) throws IOException {
        out.component("contents", this.contents);
        if (this.width != 200) {
            out.integer("width", this.width);
        }
    }
}
