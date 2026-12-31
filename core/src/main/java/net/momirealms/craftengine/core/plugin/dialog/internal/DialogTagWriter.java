package net.momirealms.craftengine.core.plugin.dialog.internal;

import io.netty.handler.codec.EncoderException;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.DialogAction;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import net.momirealms.sparrow.nbt.StringTag;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

@ApiStatus.Internal
public final class DialogTagWriter implements DialogWriter {
    private final ArrayDeque<CompoundTag> pending = new ArrayDeque<>();
    private CompoundTag current = new CompoundTag();

    private DialogTagWriter() {
    }

    public static CompoundTag write(Dialog dialog) {
        DialogTagWriter writer = new DialogTagWriter();
        try {
            dialog.write(writer);
            return writer.current;
        } catch (IOException e) {
            throw new EncoderException("Failed to encode dialog component", e);
        }
    }

    @Override
    public void key(String name, Key key) {
        this.current.putString(name, key.asString());
    }

    @Override
    public void keys(String name, List<Key> keys) {
        ListTag entries = new ListTag(new ArrayList<>(keys.size()));
        for (Key key : keys) {
            entries.add(new StringTag(key.asString()));
        }
        this.current.put(name, entries);
    }

    @Override
    public void bindAction(@Nullable DialogAction.CustomClickAction action, DialogBase base) {
        if (action != null) {
            throw new IllegalStateException("Interactive dialogs require a viewer-bound click event");
        }
    }

    @Override
    public void item(String name, Item item) {
        Tag value = item.isEmpty() ? null : item.toNBT();
        if (value == null) {
            throw new IllegalArgumentException("Invalid dialog item");
        }
        this.current.put(name, value);
    }

    @Override
    public void tag(String name, Tag tag) {
        this.current.put(name, tag.deepClone());
    }

    @Override
    public void component(String name, Component component) {
        this.current.put(name, AdventureHelper.componentToTag(component));
    }

    @Override
    public void compound(String name) {
        this.pending.push(this.current);
        CompoundTag child = new CompoundTag();
        this.current.put(name, child);
        this.current = child;
    }

    @Override
    public void list(String name, int size) {
        ListTag entries = new ListTag(new ArrayList<>(size));
        this.current.put(name, entries);
        // The writer ends each element separately, including nested lists.
        this.pending.push(this.current);
        for (int i = 0; i < size; i++) {
            entries.add(new CompoundTag());
        }
        for (int i = size - 1; i >= 0; i--) {
            this.pending.push(entries.getCompound(i));
        }
        this.current = this.pending.pop();
    }

    @Override
    public void string(String name, String value) {
        this.current.putString(name, value);
    }

    @Override
    public void bool(String name, boolean value) {
        this.current.putBoolean(name, value);
    }

    @Override
    public void integer(String name, int value) {
        this.current.putInt(name, value);
    }

    @Override
    public void number(String name, float value) {
        this.current.putFloat(name, value);
    }

    @Override
    public void end() {
        this.current = this.pending.pop();
    }
}
