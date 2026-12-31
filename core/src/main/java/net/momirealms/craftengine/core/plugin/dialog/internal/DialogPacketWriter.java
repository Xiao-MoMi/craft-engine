package net.momirealms.craftengine.core.plugin.dialog.internal;

import io.netty.buffer.ByteBufOutputStream;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.DialogAction;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

final class DialogPacketWriter extends ByteBufOutputStream implements DialogWriter {
    private final String prefix;
    @Nullable
    private final DialogSession.ActiveDialog activeDialog;
    private final boolean configuration;
    private boolean valid = true;

    DialogPacketWriter(FriendlyByteBuf buffer, @Nullable DialogSession.ActiveDialog activeDialog, boolean configuration) {
        super(buffer);
        this.prefix = activeDialog == null ? "" : "dialog/" + UUID.randomUUID() + "/";
        this.activeDialog = activeDialog;
        this.configuration = configuration;
    }

    boolean valid() {
        return this.valid;
    }

    @Override
    public void key(String name, Key key) throws IOException {
        this.field(name, Tag.TAG_STRING_ID);
        this.writeKey(key);
    }

    @Override
    public void keys(String name, List<Key> keys) throws IOException {
        this.field(name, Tag.TAG_LIST_ID);
        this.writeByte(Tag.TAG_STRING_ID);
        this.writeInt(keys.size());
        for (Key key : keys) {
            this.writeKey(key);
        }
    }

    private void writeKey(Key key) throws IOException {
        if (!this.configuration && !CraftEngine.instance().platform().hasDialog(key)) {
            this.valid = false;
            return;
        }
        this.writeUTF(key.asString());
    }

    @Override
    public void bindAction(@Nullable DialogAction.CustomClickAction action, DialogBase base) throws IOException {
        if (this.activeDialog == null) {
            return;
        }
        // The same button can occur on different pages with different input definitions.
        String path = this.activeDialog.bind(this.prefix, action, base);
        this.stringAction(action == null ? "custom" : "dynamic/custom", "id", Key.CRAFTENGINE_NAMESPACE + ":" + path);
    }

    @Override
    public void item(String name, Item item) throws IOException {
        Tag value = item.isEmpty() ? null : item.toNBT();
        if (value == null) {
            this.valid = false;
            return;
        }
        this.tag(name, value);
    }

    @Override
    public void tag(String name, Tag tag) throws IOException {
        this.field(name, tag.getId());
        tag.write(this);
    }

    private void field(String name, byte type) throws IOException {
        this.writeByte(type);
        this.writeUTF(name);
    }

    @Override
    public void compound(String name) throws IOException {
        this.field(name, Tag.TAG_COMPOUND_ID);
    }

    @Override
    public void list(String name, int size) throws IOException {
        this.field(name, Tag.TAG_LIST_ID);
        this.writeByte(Tag.TAG_COMPOUND_ID);
        this.writeInt(size);
    }

    @Override
    public void string(String name, String value) throws IOException {
        this.field(name, Tag.TAG_STRING_ID);
        this.writeUTF(value);
    }

    @Override
    public void bool(String name, boolean value) throws IOException {
        this.field(name, Tag.TAG_BYTE_ID);
        this.writeBoolean(value);
    }

    @Override
    public void integer(String name, int value) throws IOException {
        this.field(name, Tag.TAG_INT_ID);
        this.writeInt(value);
    }

    @Override
    public void number(String name, float value) throws IOException {
        this.field(name, Tag.TAG_FLOAT_ID);
        this.writeFloat(value);
    }

    @Override
    public void end() throws IOException {
        this.writeByte(Tag.TAG_END_ID);
    }
}
