package net.momirealms.craftengine.bedrock.geyser.item;

import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.definitions.BlockDefinition;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.geysermc.geyser.inventory.GeyserItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

final class GeyserItemReplacement {
    private final GeyserItemStack stack;
    private final int componentHash;
    private final int damage;
    private final ItemDefinition original;
    private final @Nullable BlockDefinition block;
    private final @Nullable NbtMap tag;
    private final ItemDefinition display;
    private final @Nullable NbtMap displayTag;
    private final boolean selected;
    private final @Nullable Previous previous;

    @Nullable
    static GeyserItemReplacement capture(GeyserItemStack stack, ItemData item, ItemData display, boolean selected, @Nullable GeyserItemReplacement last) {
        if (item == display && last == null) {
            return null;
        }
        NbtMap tag = item.getTag();
        int hash = tag != null && tag.containsKey("GeyserHash") ? tag.getInt("GeyserHash") : Objects.hashCode(stack.getComponents());
        Previous previous = null;
        if (last != null && last.stack == stack && last.componentHash == hash && last.damage == display.getDamage()) {
            // 切栏刷新可能先于客户端使用旧外观的事务。只保留同一栈上一次切换前的外观。
            if (last.selected != selected && last.display != display.getDefinition()) {
                previous = new Previous(last.display, last.displayTag, last.damage);
            } else if (last.matches(display)) {
                previous = last.previous;
                if (last.selected == selected && last.original == item.getDefinition() && last.block == item.getBlockDefinition() && Objects.equals(last.tag, tag)) {
                    return last;
                }
            }
        }
        if (item == display && previous == null) {
            return null;
        }
        return new GeyserItemReplacement(
                stack,
                hash,
                item,
                display,
                selected,
                previous
        );
    }

    private GeyserItemReplacement(
            GeyserItemStack stack,
            int componentHash,
            ItemData item,
            ItemData display,
            boolean selected,
            @Nullable Previous previous
    ) {
        this.stack = stack;
        this.damage = display.getDamage();
        this.original = item.getDefinition();
        this.block = item.getBlockDefinition();
        this.tag = item.getTag();
        this.componentHash = componentHash;
        this.display = display.getDefinition();
        this.displayTag = display.getTag();
        this.selected = selected;
        this.previous = previous;
    }

    @Nullable
    NbtMap displayTag() {
        return this.displayTag;
    }

    boolean belongsTo(@Nullable GeyserItemStack stack) {
        if (this.stack != stack) {
            return false;
        }
        DataComponents components = this.tag != null && this.tag.containsKey("GeyserHash") ? this.stack.getAllComponents() : this.stack.getComponents();
        return this.componentHash == Objects.hashCode(components);
    }

    boolean matches(ItemData item) {
        return item.getDefinition() == this.display && item.getDamage() == this.damage && Objects.equals(item.getTag(), this.displayTag);
    }

    ItemData restoreHeld(GeyserItemRuntime runtime, GeyserItemStack stack, ItemData item) {
        if (item.getNetId() > 0 && item.getNetId() != stack.getNetId()) {
            return item;
        }
        if (!this.matches(item) && (this.previous == null || !this.previous.matches(item))) {
            return item;
        }
        if (!this.belongsTo(stack)) {
            return item;
        }
        ItemDefinition current = runtime.transactionDefinition(stack, this.original);
        return this.restore(item, current, current == this.original ? this.block : null);
    }

    ItemData restore(ItemData item) {
        return this.restore(item, this.original, this.block);
    }

    private ItemData restore(ItemData item, ItemDefinition definition, @Nullable BlockDefinition block) {
        if (item.getDefinition() == definition && item.getBlockDefinition() == block && Objects.equals(item.getTag(), this.tag)) {
            return item;
        }
        return item.toBuilder().definition(definition).blockDefinition(block).tag(this.tag).build();
    }

    private record Previous(ItemDefinition display, @Nullable NbtMap tag, int damage) {

        boolean matches(ItemData item) {
            return item.getDefinition() == this.display && item.getDamage() == this.damage && Objects.equals(item.getTag(), this.tag);
        }
    }
}
