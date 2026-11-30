package net.momirealms.craftengine.bukkit.plugin.ui;

import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.core.plugin.ui.UiInput;
import net.momirealms.craftengine.core.plugin.ui.UiWindow;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.AbstractContainerMenuProxy;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.MenuTypeProxy;
import org.bukkit.inventory.InventoryView;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayDeque;
import java.util.function.Consumer;

@ApiStatus.Internal
public final class BukkitUiWindow implements UiWindow {
    private static final int MAX_PENDING_INPUTS = 128;
    private final BukkitServerPlayer viewer;
    private final Object menu;
    private final int containerId;
    private final InventoryView view;
    private final boolean anvil;
    private final Consumer<? super UiInput> handler;
    private final ArrayDeque<UiInput> pending = new ArrayDeque<>();
    private volatile boolean active = true;
    private boolean overflow;

    BukkitUiWindow(BukkitServerPlayer viewer, Object menu, int containerId, Consumer<? super UiInput> handler) {
        this.viewer = viewer;
        this.menu = menu;
        this.containerId = containerId;
        this.view = viewer.platformPlayer().getOpenInventory();
        this.anvil = AbstractContainerMenuProxy.INSTANCE.getMenuType(menu) == MenuTypeProxy.ANVIL;
        this.handler = handler;
    }

    @Override
    public BukkitServerPlayer viewer() {
        return this.viewer;
    }

    @Override
    public int containerId() {
        return this.containerId;
    }

    @Override
    public boolean isActive() {
        return this.active;
    }

    InventoryView view() {
        return this.view;
    }

    public boolean anvil() {
        return this.anvil;
    }

    public synchronized boolean offer(UiInput input) {
        if (!this.active) {
            return false;
        }
        if (this.pending.size() == MAX_PENDING_INPUTS) {
            this.overflow = true;
        } else if (!this.overflow) {
            this.pending.addLast(input);
        }
        return true;
    }

    public void tick() {
        if (!this.isCurrentMenu()) {
            this.retire();
            return;
        }
        boolean handled = false;
        try {
            for (int index = 0; index < MAX_PENDING_INPUTS && this.active; index++) {
                UiInput input;
                boolean overflowed;
                synchronized (this) {
                    overflowed = this.overflow;
                    input = this.pending.pollFirst();
                }
                if (overflowed) {
                    this.retire();
                    this.viewer.closeInventory();
                    return;
                }
                if (input == null) {
                    break;
                }
                handled = true;
                this.handler.accept(input);
                if (!this.isCurrentMenu()) {
                    this.retire();
                    return;
                }
            }
        } catch (RuntimeException exception) {
            this.viewer.plugin().logger().warn("Window input handler failed for player " + this.viewer.uuid(), exception);
            this.close();
        } finally {
            if (handled && this.isCurrentMenu()) {
                AbstractContainerMenuProxy.INSTANCE.broadcastFullState(this.menu);
            }
        }
    }

    private boolean isCurrentMenu() {
        Object player = this.viewer.minecraftPlayer();
        return player != null && PlayerProxy.INSTANCE.getContainerMenu(player) == this.menu;
    }

    public synchronized boolean retire() {
        this.active = false;
        boolean needsSync = !this.pending.isEmpty() || this.overflow;
        this.pending.clear();
        this.overflow = false;
        this.viewer.unbindUiWindow(this);
        return needsSync;
    }

    @Override
    public void close() {
        if (this.retire()) {
            this.viewer.plugin().scheduler().platform().run(() -> {
                if (this.isCurrentMenu()) {
                    AbstractContainerMenuProxy.INSTANCE.broadcastFullState(this.menu);
                }
            }, null, this.viewer);
        }
    }
}
