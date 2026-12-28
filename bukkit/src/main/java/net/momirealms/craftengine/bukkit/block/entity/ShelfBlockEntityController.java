package net.momirealms.craftengine.bukkit.block.entity;

import net.momirealms.craftengine.bukkit.block.entity.renderer.dynamic.DynamicShelfBlockEntityElement;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.momirealms.sparrow.nbt.CompoundTag;
import net.momirealms.sparrow.nbt.ListTag;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public final class ShelfBlockEntityController extends BlockEntityController {
    public static final int SLOT_COUNT = 3;
    private static final int ALL_SLOTS = (1 << SLOT_COUNT) - 1;
    private final Property<Direction> facing;
    private final Item[] items = new Item[SLOT_COUNT];
    private final DynamicShelfBlockEntityElement[] elements = new DynamicShelfBlockEntityElement[SLOT_COUNT];
    private int changedSlots;

    public ShelfBlockEntityController(BlockEntity blockEntity) {
        super(blockEntity);
        this.facing = blockEntity.blockState.getProperty("facing");
        Arrays.fill(this.items, Item.empty());
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            this.elements[slot] = new DynamicShelfBlockEntityElement(blockEntity.pos, slot);
        }
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        for (DynamicShelfBlockEntityElement element : this.elements) {
            consumer.accept(element);
        }
    }

    @NotNull
    public Item item(int slot) {
        return this.items[slot];
    }

    public void setItem(int slot, @NotNull Item item) {
        if (this.items[slot].isEmpty() && item.isEmpty()) {
            return;
        }
        this.items[slot] = item;
        this.changedSlots |= 1 << slot;
    }

    public void sync() {
        if (this.changedSlots == 0) {
            return;
        }
        int slots = this.changedSlots;
        this.changedSlots = 0;
        super.blockEntity.world.blockEntityChanged(super.blockEntity.pos);
        this.refresh(super.blockEntity.blockState.get(this.facing), slots);
    }

    @Override
    public void preBlockStateChange(ImmutableBlockState newState) {
        Direction direction = newState.get(this.facing);
        if (direction != super.blockEntity.blockState.get(this.facing)) {
            this.refresh(direction, ALL_SLOTS);
        }
    }

    private void refresh(Direction direction, int slots) {
        CEChunk chunk = super.blockEntity.world == null ? null : super.blockEntity.world.getChunkAtIfLoaded(super.blockEntity.pos);
        List<Player> viewers = chunk == null ? List.of() : chunk.getTrackedBy();
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            if ((slots & (1 << slot)) == 0) {
                continue;
            }
            DynamicShelfBlockEntityElement element = this.elements[slot];
            boolean wasVisible = element.hasItem();
            Item item = this.items[slot];
            if (!wasVisible && item.isEmpty()) {
                continue;
            }
            element.setItem(direction, item);
            for (Player player : viewers) {
                if (!player.isDynamicBlockEntityVisible(super.blockEntity.pos)) {
                    continue;
                }
                if (item.isEmpty()) {
                    element.hide(player);
                } else if (wasVisible) {
                    element.update(player);
                } else {
                    element.show(player);
                }
            }
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        Arrays.fill(this.items, Item.empty());
        ListTag items = tag.getList("items");
        if (items != null) {
            int version = tag.getInt("data_version", VersionHelper.WORLD_VERSION);
            for (int i = 0; i < items.size(); i++) {
                CompoundTag item = items.getCompound(i);
                if (item == null) {
                    continue;
                }
                int slot = Byte.toUnsignedInt(item.getByte("slot"));
                if (slot >= SLOT_COUNT) {
                    continue;
                }
                Object stack = ItemStackUtils.parseCachedMinecraftItem(item, version);
                if (stack != null) {
                    this.items[slot] = ItemStackUtils.wrap(stack);
                }
            }
        }
        this.changedSlots = 0;
        this.refresh(super.blockEntity.blockState.get(this.facing), ALL_SLOTS);
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        ListTag items = new ListTag();
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            Item item = this.items[slot];
            if (!item.isEmpty() && ItemStackUtils.saveMinecraftItemStackAsTag(item.minecraftItem()) instanceof CompoundTag saved) {
                saved.putByte("slot", (byte) slot);
                items.add(saved);
            }
        }
        tag.put("items", items);
        tag.putInt("data_version", VersionHelper.WORLD_VERSION);
    }

    @Override
    public void onRemove() {
        Vec3d center = Vec3d.atCenterOf(super.blockEntity.pos);
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            Item item = this.items[slot];
            if (!item.isEmpty()) {
                this.items[slot] = Item.empty();
                super.blockEntity.world.world().dropItemNaturally(center, item);
            }
        }
    }
}
