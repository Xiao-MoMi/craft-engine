package net.momirealms.craftengine.core.plugin.dialog.internal;

import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.dialog.Dialog;
import net.momirealms.craftengine.core.plugin.dialog.DialogBase;
import net.momirealms.craftengine.core.plugin.dialog.action.ActionButton;
import net.momirealms.craftengine.core.plugin.dialog.action.DialogAction;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.nbt.Tag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

@ApiStatus.Internal
public interface DialogWriter {

    static int checkWidth(int width) {
        if (width < 1 || width > 1024) {
            throw new IllegalArgumentException("Dialog width must be between 1 and 1024");
        }
        return width;
    }

    static int checkColumns(int columns) {
        if (columns < 1) {
            throw new IllegalArgumentException("Dialog column count must be positive");
        }
        return columns;
    }

    default void button(String name, ActionButton button, DialogBase base) throws IOException {
        this.compound(name);
        button.write(this, base);
        this.end();
    }

    default void columns(int columns, @Nullable ActionButton exitAction, DialogBase base) throws IOException {
        if (columns != 2) {
            this.integer("columns", columns);
        }
        if (exitAction != null) {
            this.button("exit_action", exitAction, base);
        }
    }

    default void buttonWidth(int width) throws IOException {
        if (width != 150) {
            this.integer("button_width", width);
        }
    }

    default void stringAction(String type, String field, String value) throws IOException {
        this.compound("action");
        this.string("type", type);
        this.string(field, value);
        this.end();
    }

    default void component(String name, Component component) throws IOException {
        this.tag(name, AdventureHelper.componentToTag(component));
    }

    default void dialog(Dialog dialog) throws IOException {
        this.compound("dialog");
        dialog.write(this);
        this.end();
    }

    void key(String name, Key key) throws IOException;

    void keys(String name, List<Key> keys) throws IOException;

    void bindAction(@Nullable DialogAction.CustomClickAction action, DialogBase base) throws IOException;

    void item(String name, Item item) throws IOException;

    void tag(String name, Tag tag) throws IOException;

    void compound(String name) throws IOException;

    void list(String name, int size) throws IOException;

    void string(String name, String value) throws IOException;

    void bool(String name, boolean value) throws IOException;

    void integer(String name, int value) throws IOException;

    void number(String name, float value) throws IOException;

    void end() throws IOException;
}
