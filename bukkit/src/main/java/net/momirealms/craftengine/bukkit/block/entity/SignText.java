package net.momirealms.craftengine.bukkit.block.entity;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.TextComponent;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.proxy.minecraft.network.chat.ComponentProxy;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

record SignText(Component[] messages) {
    static final SignText EMPTY = new SignText(new Component[]{Component.empty(), Component.empty(), Component.empty(), Component.empty()});

    boolean isEmpty() {
        return this == EMPTY;
    }

    Component displayText() {
        return Component.join(JoinConfiguration.newlines(), this.messages);
    }

    String[] lines() {
        String[] lines = new String[this.messages.length];
        for (int i = 0; i < this.messages.length; i++) {
            lines[i] = plainText(this.messages[i]);
        }
        return lines;
    }

    private static String plainText(Component message) {
        if (message instanceof TextComponent text && text.children().isEmpty()) {
            return text.content();
        }
        return ComponentProxy.INSTANCE.getString(ComponentUtils.adventureToMinecraft(message));
    }

    SignText withMessages(String[] lines) {
        if (lines.length != this.messages.length) {
            throw new IllegalArgumentException("A sign must have four lines per side");
        }
        Component[] updated = null;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].equals(plainText(this.messages[i]))) {
                if (updated == null) {
                    updated = this.messages.clone();
                }
                updated[i] = Component.text(lines[i]);
            }
        }
        return updated == null ? this : of(updated);
    }

    private static SignText of(Component[] messages) {
        return Arrays.equals(messages, EMPTY.messages) ? EMPTY : new SignText(messages);
    }

    static SignText load(@Nullable CompoundTag side) {
        ListTag list = side == null ? null : side.getList("messages");
        if (list == null || list.size() != EMPTY.messages.length) {
            return EMPTY;
        }
        Component[] messages = new Component[list.size()];
        for (int i = 0; i < messages.length; i++) {
            messages[i] = AdventureHelper.tagToComponent(list.get(i));
        }
        return of(messages);
    }

    CompoundTag save() {
        ListTag list = new ListTag();
        for (Component message : this.messages) {
            list.add(AdventureHelper.componentToTag(message));
        }
        CompoundTag side = new CompoundTag();
        side.put("messages", list);
        return side;
    }
}
