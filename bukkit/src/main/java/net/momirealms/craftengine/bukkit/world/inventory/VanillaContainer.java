package net.momirealms.craftengine.bukkit.world.inventory;

import net.momirealms.craftengine.bukkit.plugin.injector.ContainerGenerator;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.world.DelegatingContainer;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.Container;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.WorldlyContainer;
import net.momirealms.craftengine.proxy.minecraft.world.ContainerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.WorldlyContainerProxy;
import org.bukkit.Location;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public class VanillaContainer implements Container {
    protected final Object handle;

    private VanillaContainer(Object handle) {
        this.handle = handle;
    }

    public static Container wrap(Object handle) {
        if (handle instanceof DelegatingContainer delegating) {
            return delegating.getContainer();
        }
        if (WorldlyContainerProxy.CLASS.isInstance(handle)) {
            return new Worldly(handle);
        }
        return new VanillaContainer(ContainerProxy.CLASS.cast(handle));
    }

    public static Object unwrap(Container container) {
        if (container instanceof VanillaContainer vanilla) {
            return vanilla.handle;
        }
        return ContainerGenerator.create(container);
    }

    @Override
    public int containerSize() {
        return ContainerProxy.INSTANCE.getContainerSize(this.handle);
    }

    @Override
    public boolean isEmpty() {
        return ContainerProxy.INSTANCE.isEmpty(this.handle);
    }

    @Override
    public Item getItem(int slot) {
        return ItemStackUtils.wrap(ContainerProxy.INSTANCE.getItem(this.handle, slot));
    }

    @Override
    public Item removeItem(int slot, int count) {
        return ItemStackUtils.wrap(ContainerProxy.INSTANCE.removeItem(this.handle, slot, count));
    }

    @Override
    public Item removeItemNoUpdate(int slot) {
        return ItemStackUtils.wrap(ContainerProxy.INSTANCE.removeItemNoUpdate(this.handle, slot));
    }

    @Override
    public void setItem(int slot, Item item) {
        ContainerProxy.INSTANCE.setItem(this.handle, slot, item.minecraftItem());
    }

    @Override
    public int maxStackSize() {
        return ContainerProxy.INSTANCE.getMaxStackSize(this.handle);
    }

    @Override
    public int getMaxStackSize(Item item) {
        if (VersionHelper.isOrAbove1_20_5) {
            return ContainerProxy.INSTANCE.getMaxStackSize(this.handle, item.minecraftItem());
        }
        return Container.super.getMaxStackSize(item);
    }

    @Override
    public void setMaxStackSize(int size) {
        ContainerProxy.INSTANCE.setMaxStackSize(this.handle, size);
    }

    @Override
    public void setChanged() {
        ContainerProxy.INSTANCE.setChanged(this.handle);
    }

    @Override
    public boolean stillValid(Player player) {
        return ContainerProxy.INSTANCE.stillValid(this.handle, player.minecraftPlayer());
    }

    @Override
    public void startOpen(Player player) {
        if (VersionHelper.isOrAbove1_21_9) {
            ContainerProxy.INSTANCE.startOpen(this.handle, player.minecraftPlayer());
        } else {
            ContainerProxy.INSTANCE.startOpen$legacy(this.handle, player.minecraftPlayer());
        }
    }

    @Override
    public void stopOpen(Player player) {
        if (VersionHelper.isOrAbove1_21_9) {
            ContainerProxy.INSTANCE.stopOpen(this.handle, player.minecraftPlayer());
        } else {
            ContainerProxy.INSTANCE.stopOpen$legacy(this.handle, player.minecraftPlayer());
        }
    }

    @Override
    public boolean canPlaceItem(int slot, Item item) {
        return ContainerProxy.INSTANCE.canPlaceItem(this.handle, slot, item.minecraftItem());
    }

    @Override
    public boolean canTakeItem(Container destination, int sourceSlot, Item item) {
        return ContainerProxy.INSTANCE.canTakeItem(this.handle, unwrap(destination), sourceSlot, item.minecraftItem());
    }

    @Override
    public boolean hasAnyMatching(Predicate<Item> predicate) {
        return ContainerProxy.INSTANCE.hasAnyMatching(this.handle, stack -> predicate.test(ItemStackUtils.wrap(stack)));
    }

    @Override
    public void clearContent() {
        ContainerProxy.INSTANCE.clearContent(this.handle);
    }

    @Override
    public List<Item> contents() {
        return new AbstractList<>() {
            @Override
            public int size() {
                return VanillaContainer.this.containerSize();
            }

            @Override
            public Item get(int index) {
                return VanillaContainer.this.getItem(Objects.checkIndex(index, this.size()));
            }

            @Override
            public Item set(int index, Item item) {
                Item previous = this.get(index);
                VanillaContainer.this.setItem(index, item);
                return previous;
            }

            @Override
            public void clear() {
                VanillaContainer.this.clearContent();
            }
        };
    }

    @Override
    @Nullable
    public WorldPosition position() {
        Location location = ContainerProxy.INSTANCE.getLocation(this.handle);
        return location == null ? null : LocationUtils.toWorldPosition(location);
    }

    private static final class Worldly extends VanillaContainer implements WorldlyContainer {

        private Worldly(Object handle) {
            super(handle);
        }

        @Override
        public int[] getSlotsForFace(Direction direction) {
            return WorldlyContainerProxy.INSTANCE.getSlotsForFace(super.handle, DirectionUtils.toNMSDirection(direction));
        }

        @Override
        public boolean canPlaceItemThroughFace(int slot, Item stack, @Nullable Direction direction) {
            Object side = direction == null ? null : DirectionUtils.toNMSDirection(direction);
            return WorldlyContainerProxy.INSTANCE.canPlaceItemThroughFace(super.handle, slot, stack.minecraftItem(), side);
        }

        @Override
        public boolean canTakeItemThroughFace(int slot, Item stack, Direction direction) {
            return WorldlyContainerProxy.INSTANCE.canTakeItemThroughFace(super.handle, slot, stack.minecraftItem(), DirectionUtils.toNMSDirection(direction));
        }
    }
}
