package net.momirealms.craftengine.core.plugin.dialog.body;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.dialog.internal.DialogWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

public sealed interface DialogBody permits PlainMessage, ItemBody {

    static PlainMessage plainMessage(Component contents) {
        return PlainMessage.create(contents);
    }

    static PlainMessage plainMessage(Component contents, int width) {
        return PlainMessage.create(contents, width);
    }

    static ItemBody.Builder item(Item item) {
        return new ItemBody.Builder(item);
    }

    static ItemBody item(
            Item item,
            @Nullable PlainMessage description,
            boolean showDecorations,
            boolean showTooltip,
            int width,
            int height
    ) {
        return ItemBody.create(
                item,
                description,
                showDecorations,
                showTooltip,
                width,
                height
        );
    }

    @ApiStatus.Internal
    void write(DialogWriter out) throws IOException;
}
