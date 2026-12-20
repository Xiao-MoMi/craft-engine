package net.momirealms.craftengine.bedrock.geyser.item;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.momirealms.craftengine.bedrock.geyser.network.GeyserPacketEvent;
import net.momirealms.craftengine.bedrock.geyser.player.GeyserPlayer;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.definitions.BlockDefinition;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.ContainerId;
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData;
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest;
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventoryActionData;
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.ItemUseTransaction;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.entity.type.LivingEntity;
import org.geysermc.geyser.inventory.*;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.util.InventoryUtils;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.ResolvableProfile;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class GeyserSelectedItemHandler {
    private static final int PRUNE_INTERVAL = 32;
    private final GeyserPlayer player;
    private final GeyserSession session;
    private ScheduledFuture<?> task;
    private InventoryRefresh pending;
    private IntOpenHashSet liveNetIds;
    private int transactionsUntilPrune = PRUNE_INTERVAL;
    private final GeyserItemRuntime runtime;
    private final GeyserHeadItemViews heads;
    private final Int2ObjectOpenHashMap<Replacement> originals = new Int2ObjectOpenHashMap<>();
    private int selectedSlot;
    private String dimension;

    GeyserSelectedItemHandler(GeyserPlayer player, GeyserItemRuntime runtime, GeyserHeadItemViews heads) {
        this.player = player;
        this.session = player.session();
        this.runtime = runtime;
        this.heads = heads;
        this.selectedSlot = this.session.getPlayerInventory().getHeldItemSlot();
    }

    static GeyserSelectedItemHandler install(GeyserPlayer player, GeyserItemRuntime runtime, GeyserHeadItemViews heads, boolean usesDimension) {
        GeyserSelectedItemHandler handler = new GeyserSelectedItemHandler(player, runtime, heads);
        // 匹配与槽位读取均在 Geyser 事件循环执行，不能在网络线程临时修改匹配上下文。
        if (usesDimension && player.session().isSpawned()) {
            player.session().executeInEventLoop(handler::onWorldChanged);
        }
        return handler;
    }

    public void close() {
        if (this.task != null) {
            this.task.cancel(false);
        }
        this.pending = null;
        this.originals.clear();
    }

    public boolean hasReplacements() {
        return !this.originals.isEmpty();
    }

    @Nullable
    String displayedName(int netId) {
        Replacement replacement = this.originals.get(netId);
        NbtMap tag = replacement == null ? null : replacement.displayTag();
        return tag == null ? null : tag.getCompound("display").getString("Name");
    }

    public void onWorldChanged() {
        if (this.player.isClosed()) {
            return;
        }
        if (!this.session.isSpawned()) {
            // Login/respawn has committed the world ID but the client may still be inside its loading screen.
            if (this.task == null) {
                this.task = this.session.scheduleInEventLoop(() -> {
                    this.task = null;
                    this.onWorldChanged();
                }, 1, TimeUnit.SECONDS);
            }
            return;
        }
        if (this.task != null) {
            this.task.cancel(false);
            this.task = null;
        }
        String world = this.runtime.dimension();
        if (!Objects.equals(this.dimension, world)) {
            this.dimension = world;
            this.dirtySlots().full = true;
        }
    }

    public void onSelectedSlotChanged() {
        if (!this.player.isClosed() && this.runtime.usesSelection()) {
            PlayerInventory inventory = this.session.getPlayerInventory();
            int selected = inventory.getHeldItemSlot();
            if (selected != this.selectedSlot) {
                InventoryRefresh slots = this.dirtySlots();
                slots.player |= 1L << inventory.getOffsetForHotbar(this.selectedSlot);
                slots.player |= 1L << inventory.getOffsetForHotbar(selected);
                this.selectedSlot = selected;
            }
        }
    }

    public void restoreEquipment(MobEquipmentPacket equipment) {
        int slot = equipment.getHotbarSlot();
        int netId = 0;
        if (equipment.getContainerId() == ContainerId.INVENTORY && slot >= 0 && slot < 9) {
            netId = this.session.getPlayerInventory().getItem(slot + 36).getNetId();
        }
        equipment.setItem(this.restore(equipment.getItem(), netId));
    }

    public void restoreTransaction(InventoryTransactionPacket transaction) {
        transaction.setItemInHand(this.restore(transaction.getItemInHand(), this.session.getPlayerInventory().getItemInHand().getNetId()));
        this.restoreActions(transaction.getActions());
    }

    public void restorePlayerInput(PlayerAuthInputPacket input) {
        if (input.getItemStackRequest() != null && !this.player.tooltipStyles().isEmpty()) {
            this.restoreRequest(input.getItemStackRequest());
        }
        ItemUseTransaction transaction = input.getItemUseTransaction();
        if (transaction != null) {
            transaction.setItemInHand(this.restore(transaction.getItemInHand(), this.session.getPlayerInventory().getItemInHand().getNetId()));
            this.restoreActions(transaction.getActions());
        }
    }

    public void restoreStackRequests(ItemStackRequestPacket packet) {
        for (ItemStackRequest request : packet.getRequests()) {
            this.restoreRequest(request);
        }
    }

    private void restoreRequest(ItemStackRequest request) {
        String[] names = request.getFilterStrings();
        for (int i = 0; i < names.length; i++) {
            names[i] = GeyserTooltipStyles.restoreAnvilName(names[i], this.player);
        }
    }

    public void restoreFilterText(FilterTextPacket packet) {
        packet.setText(GeyserTooltipStyles.restoreAnvilName(packet.getText(), this.player));
    }

    private void restoreActions(List<InventoryActionData> actions) {
        StackIndex index = !actions.isEmpty() && !this.originals.isEmpty() ? new StackIndex() : null;
        for (int i = 0; i < actions.size(); i++) {
            InventoryActionData action = actions.get(i);
            ItemData from = this.restore(action.getFromItem(), 0, index);
            ItemData to = this.restore(action.getToItem(), 0, index);
            if (from != action.getFromItem() || to != action.getToItem()) {
                actions.set(i, new InventoryActionData(action.getSource(), action.getSlot(), from, to, action.getStackNetworkId()));
            }
        }
    }

    public void onInventoryContent(GeyserPacketEvent<InventoryContentPacket> event) {
        InventoryContentPacket inventory = event.packet();
        int container = inventory.getContainerId();
        boolean openContainer = this.isOpenContainer(container);
        List<ItemData> contents = inventory.getContents();
        List<ItemData> changed = null;
        StackIndex index = contents.size() > 1 && (this.runtime.hasTints() || !this.player.tooltipStyles().isEmpty()) ? new StackIndex() : null;
        for (int slot = 0; slot < contents.size(); slot++) {
            ItemData original = contents.get(slot);
            ItemData item = this.renderSlot(original, container, slot, openContainer, index);
            if (item != original) {
                if (changed == null) {
                    changed = new ArrayList<>(contents);
                }
                changed.set(slot, item);
            }
        }
        if (changed != null) {
            inventory.setContents(changed);
        }
    }

    public void onInventorySlot(GeyserPacketEvent<InventorySlotPacket> event) {
        InventorySlotPacket inventory = event.packet();
        int container = inventory.getContainerId();
        inventory.setItem(this.renderSlot(inventory.getItem(), container, inventory.getSlot(), this.isOpenContainer(container), null));
    }

    public void onArmorEquipment(GeyserPacketEvent<MobArmorEquipmentPacket> event) {
        MobArmorEquipmentPacket armor = event.packet();
        armor.setHelmet(this.heads.equipped(armor.getHelmet()));
    }

    public void onEquipment(GeyserPacketEvent<MobEquipmentPacket> event) {
        MobEquipmentPacket equipment = event.packet();
        boolean own = equipment.getRuntimeEntityId() == this.session.getPlayerEntity().geyserId();
        boolean mainHand = equipment.getContainerId() == ContainerId.INVENTORY;
        GeyserItemStack stack;
        if (own) {
            PlayerInventory inventory = this.session.getPlayerInventory();
            if (mainHand) {
                stack = inventory.getItemInHand();
            } else {
                stack = inventory.getOffhand();
            }
        } else {
            Entity entity = this.session.getEntityCache().getEntityByGeyserId(equipment.getRuntimeEntityId());
            if (!(entity instanceof LivingEntity living)) {
                return;
            }
            if (mainHand) {
                stack = living.getMainHandItem();
            } else {
                stack = living.getOffHandItem();
            }
        }
        if (stack != null) {
            equipment.setItem(this.renderEquipment(equipment.getItem(), own && mainHand, stack));
        }
    }

    public void onAddPlayer(GeyserPacketEvent<AddPlayerPacket> event) {
        AddPlayerPacket packet = event.packet();
        Entity entity = this.session.getEntityCache().getEntityByGeyserId(packet.getRuntimeEntityId());
        if (entity instanceof LivingEntity living) {
            packet.setHand(this.renderEquipment(packet.getHand(), false, living.getMainHandItem()));
        }
    }

    public void onStackResponse(GeyserPacketEvent<ItemStackResponsePacket> event) {
        this.dirtySlots().add(event.packet(), this.session.getInventoryHolder());
    }

    private boolean isOpenContainer(int container) {
        if (container == ContainerId.INVENTORY) {
            return false;
        }
        Inventory open = this.session.getOpenInventory();
        return open != null && open.getBedrockId() == container;
    }

    private ItemData renderSlot(ItemData item, int container, int slot, boolean openContainer, @Nullable StackIndex index) {
        boolean helmet = container == ContainerId.ARMOR && slot == 0;
        if (item == null || item.getNetId() <= 0 || (helmet && this.player.tooltipStyles().isEmpty())) {
            return helmet ? this.heads.equipped(item) : item;
        }
        boolean selected = container == ContainerId.INVENTORY && slot == this.session.getPlayerInventory().getHeldItemSlot() && this.runtime.hasSelected(item);
        GeyserItemTints tints = this.runtime.tints(item);
        boolean cursor = container == ContainerId.UI && slot == 0;
        boolean head = (openContainer || container == ContainerId.INVENTORY || cursor)
                && item.getDamage() == 0 && GeyserPlayerHeads.isHead(item.getDefinition().getIdentifier());
        if (!head && !selected && tints == GeyserItemTints.DEFAULT && this.player.tooltipStyles().isEmpty()) {
            return item;
        }
        GeyserItemStack stack = this.findStack(item.getNetId(), container, slot, index);
        if (stack != null) {
            View view = View.INVENTORY;
            ItemDefinition skin = null;
            if (head) {
                boolean canShowViewer = this.player.viewerPackLoaded() && this.heads.hasViewerModels();
                boolean nativeHead = GeyserPlayerHeads.isCustomSkull(item.getDefinition().getIdentifier());
                boolean canUseCollected = !nativeHead && this.heads.hasCollected();
                ResolvableProfile profile = canShowViewer || canUseCollected ? stack.getComponent(DataComponentTypes.PROFILE) : null;
                if (nativeHead) {
                    skin = item.getDefinition();
                } else if (canUseCollected) {
                    skin = this.heads.collected(profile);
                }
                if (canShowViewer && GeyserPlayerHeads.isViewer(this.session, profile)) {
                    view = View.VIEWER_HEAD;
                } else if (skin != null && (!nativeHead || this.heads.hasModels(skin) || this.originals.containsKey(item.getNetId()))) {
                    view = View.HEAD;
                }
            }
            item = this.render(
                    item,
                    selected,
                    stack,
                    tints,
                    view,
                    skin
            );
        }
        return helmet ? this.heads.equipped(item) : item;
    }

    private InventoryRefresh dirtySlots() {
        if (this.pending == null) {
            this.pending = new InventoryRefresh();
            this.session.executeInEventLoop(this::flushSlots);
        }
        return this.pending;
    }

    private void flushSlots() {
        InventoryRefresh slots = this.pending;
        this.pending = null;
        if (slots == null || this.player.isClosed()) {
            return;
        }
        if (!this.originals.isEmpty() && (slots.full || this.overCapacity() || (slots.prune && --this.transactionsUntilPrune <= 0))) {
            this.transactionsUntilPrune = PRUNE_INTERVAL;
            if (this.liveNetIds == null) {
                this.liveNetIds = new IntOpenHashSet();
            }
            this.liveNetIds.clear();
            PlayerInventory inventory = this.session.getPlayerInventory();
            this.collectIds(inventory);
            this.collectIds(this.session.getOpenInventory());
            this.liveNetIds.add(inventory.getCursor().getNetId());
            this.originals.keySet().retainAll(this.liveNetIds);
        }
        InventoryHolder<?> open = this.session.getInventoryHolder();
        boolean tooltipOnly = this.player.items() == null;
        if (slots.full || (slots.holder != null && slots.holder != open)) {
            if (tooltipOnly) {
                return;
            }
            this.session.getPlayerInventoryHolder().updateInventory();
            InventoryUtils.updateCursor(this.session);
            if (open != null) {
                open.updateInventory();
            }
            return;
        }
        // 单独启用提示框时，客户端已预测普通物品的移动，只需刷新带样式的栈。
        for (long mask = slots.player; mask != 0; mask &= mask - 1) {
            int slot = Long.numberOfTrailingZeros(mask);
            if (!tooltipOnly || this.hasTooltip(this.session.getPlayerInventory().getItem(slot))) {
                this.session.getPlayerInventoryHolder().updateSlot(slot);
            }
        }
        if (slots.cursor && (!tooltipOnly || this.hasTooltip(this.session.getPlayerInventory().getCursor()))) {
            InventoryUtils.updateCursor(this.session);
        }
        if (slots.open != null) {
            for (int slot = slots.open.nextSetBit(0); slot >= 0; slot = slots.open.nextSetBit(slot + 1)) {
                if (!tooltipOnly || this.hasTooltip(open.inventory().getItem(slot))) {
                    open.updateSlot(slot);
                }
            }
        }
    }

    private boolean hasTooltip(GeyserItemStack stack) {
        return !stack.isEmpty() && GeyserTooltipStyles.prefix(stack, this.player.tooltipStyles()) != null;
    }

    private boolean overCapacity() {
        Inventory open = this.session.getOpenInventory();
        return this.originals.size() > this.session.getPlayerInventory().getSize() + (open == null ? 0 : open.getSize()) + 1 + PRUNE_INTERVAL;
    }

    private void collectIds(@Nullable Inventory inventory) {
        if (inventory != null) {
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                this.liveNetIds.add(inventory.getItem(slot).getNetId());
            }
        }
    }

    private static final class StackIndex {
        private Int2ObjectOpenHashMap<GeyserItemStack> stacks;

        private void add(@Nullable Inventory inventory) {
            if (inventory != null) {
                for (int slot = 0; slot < inventory.getSize(); slot++) {
                    GeyserItemStack stack = inventory.getItem(slot);
                    if (!stack.isEmpty()) {
                        this.stacks.putIfAbsent(stack.getNetId(), stack);
                    }
                }
            }
        }
    }

    @Nullable
    private GeyserItemStack findStack(int netId, int container, int slot, @Nullable StackIndex index) {
        PlayerInventory player = this.session.getPlayerInventory();
        Inventory source = player;
        if (container == ContainerId.INVENTORY && slot >= 0 && slot < 36) {
            slot = slot < 9 ? player.getOffsetForHotbar(slot) : slot;
        } else if (container == ContainerId.OFFHAND && slot == 0) {
            slot = 45;
        } else if (container == ContainerId.ARMOR && slot >= 0 && slot < 4) {
            slot += 5;
        } else {
            source = this.session.getOpenInventory();
            if (source == null || source.getBedrockId() != container || slot < 0 || slot >= source.getSize()) {
                return this.findStack(netId, index);
            }
        }
        // 箱子可直接按槽位读取。酿造台等容器会重排槽位，旧包也可能已失效，必须核对网络 ID。
        GeyserItemStack stack = source.getItem(slot);
        return stack.getNetId() == netId ? stack : this.findStack(netId, index);
    }

    @Nullable
    private GeyserItemStack findStack(int netId, @Nullable StackIndex index) {
        if (netId <= 0) {
            return null;
        }
        PlayerInventory inventory = this.session.getPlayerInventory();
        if (inventory.getCursor().getNetId() == netId) {
            return inventory.getCursor();
        }
        if (index != null) {
            if (index.stacks == null) {
                Inventory open = this.session.getOpenInventory();
                index.stacks = new Int2ObjectOpenHashMap<>(inventory.getSize() + (open == null ? 0 : open.getSize()));
                index.add(inventory);
                index.add(open);
            }
            return index.stacks.get(netId);
        }
        GeyserItemStack stack = findStack(inventory, netId);
        return stack != null ? stack : findStack(this.session.getOpenInventory(), netId);
    }

    @Nullable
    private static GeyserItemStack findStack(@Nullable Inventory inventory, int netId) {
        if (inventory != null) {
            for (int slot = 0; slot < inventory.getSize(); slot++) {
                GeyserItemStack stack = inventory.getItem(slot);
                if (!stack.isEmpty() && stack.getNetId() == netId) {
                    return stack;
                }
            }
        }
        return null;
    }

    private ItemData renderEquipment(ItemData item, boolean selected, GeyserItemStack stack) {
        if (item == null || stack.isEmpty()) {
            return item;
        }
        return this.render(
                item,
                selected && this.runtime.hasSelected(item),
                stack,
                this.runtime.tints(item),
                View.EQUIPMENT,
                null
        );
    }

    private enum View {
        EQUIPMENT, INVENTORY, VIEWER_HEAD, HEAD
    }

    private ItemData render(
            ItemData item,
            boolean useSelected,
            GeyserItemStack stack,
            GeyserItemTints tints,
            View view,
            @Nullable ItemDefinition skin
    ) {
        Map<String, String> styles = this.player.tooltipStyles();
        String prefix = view != View.EQUIPMENT && !styles.isEmpty() ? GeyserTooltipStyles.prefix(stack, styles) : null;
        boolean head = view == View.VIEWER_HEAD || view == View.HEAD;
        if (!head && prefix == null && !useSelected && tints == GeyserItemTints.DEFAULT) {
            return item;
        }
        // 队列中的旧物品包不能读取新物品的颜色。保留 Geyser 原有的组件校验标记。
        NbtMap tag = item.getTag();
        DataComponents components = null;
        if (tag != null && tag.containsKey("GeyserHash")) {
            components = stack.getAllComponents();
            if (tag.getInt("GeyserHash") != components.hashCode()) {
                return item;
            }
        }
        ItemData target = item;
        if (useSelected) {
            ItemData selectedItem = this.runtime.selected(stack);
            if (selectedItem.getDefinition() != item.getDefinition()) {
                tints = this.runtime.tints(selectedItem);
            }
            if (selectedItem.getDefinition() != item.getDefinition() || selectedItem.getBlockDefinition() != item.getBlockDefinition()) {
                target = item.toBuilder().definition(selectedItem.getDefinition()).blockDefinition(selectedItem.getBlockDefinition()).build();
            }
        }
        if (tints != GeyserItemTints.DEFAULT) {
            target = tints.render(components == null ? stack::getComponent : components::get, target);
        }
        // 铁砧将输入栏的物品名直接用于重命名，保留 Geyser 发送的原名。
        if (prefix != null && !(this.session.getOpenInventory() instanceof AnvilContainer anvil && anvil.getInput() == stack)) {
            target = GeyserTooltipStyles.apply(target, stack, prefix, this.player);
        }
        if (head && target.getDefinition() == item.getDefinition()) {
            ItemDefinition display = this.heads.display(this.session, stack, components, view == View.VIEWER_HEAD, skin);
            if (display != null && display != item.getDefinition()) {
                target = target.toBuilder().definition(display).blockDefinition(null).build();
            }
        }
        if (view == View.EQUIPMENT && item.getNetId() > 0 && !styles.isEmpty() && this.originals.containsKey(item.getNetId())) {
            return target;
        }
        if (target != item && item.getNetId() > 0) {
            this.originals.put(item.getNetId(), new Replacement(item, target));
            if (this.pending == null && this.overCapacity()) {
                this.dirtySlots();
            }
        } else if ((head || useSelected) && item.getNetId() > 0 && !GeyserTooltipStyles.marked(item)) {
            this.originals.remove(item.getNetId());
        }
        return target;
    }

    @Nullable
    ItemData restore(@Nullable ItemData item, int slotNetId) {
        return this.restore(item, slotNetId, null);
    }

    @Nullable
    private ItemData restore(@Nullable ItemData item, int slotNetId, @Nullable StackIndex index) {
        item = this.heads.restore(item);
        if (item == null || this.originals.isEmpty()) {
            return item;
        }
        if (!this.heads.isSlotReplacement(item) && !this.runtime.hasSelected(item) && this.runtime.tints(item) == GeyserItemTints.DEFAULT && !GeyserTooltipStyles.marked(item)) {
            return item;
        }
        int netId = item.getNetId() > 0 ? item.getNetId() : slotNetId;
        Replacement replacement = this.originals.get(netId);
        if (replacement != null && netId != slotNetId && this.findStack(netId, index) == null) {
            this.originals.remove(netId);
            replacement = null;
        }
        if (replacement == null && item.getNetId() <= 0) {
            // A delayed sweep can retain a former stack; only a live stack can supply a missing network ID.
            StackIndex live = index == null ? new StackIndex() : index;
            ObjectIterator<Int2ObjectMap.Entry<Replacement>> iterator = this.originals.int2ObjectEntrySet().fastIterator();
            while (iterator.hasNext()) {
                Int2ObjectMap.Entry<Replacement> entry = iterator.next();
                Replacement candidate = entry.getValue();
                if (candidate.matches(item) && this.findStack(entry.getIntKey(), live) != null) {
                    return candidate.restore(item);
                }
            }
        }
        return replacement != null && replacement.matches(item) ? replacement.restore(item) : item;
    }

    private record Replacement(ItemDefinition original, @Nullable BlockDefinition block, @Nullable NbtMap tag, ItemDefinition display, @Nullable NbtMap displayTag) {
        Replacement(ItemData original, ItemData display) {
            this(original.getDefinition(), original.getBlockDefinition(), original.getTag(), display.getDefinition(), display.getTag());
        }

        boolean matches(ItemData item) {
            return item.getDefinition() == this.display && Objects.equals(item.getTag(), this.displayTag);
        }

        ItemData restore(ItemData item) {
            if (item.getDefinition() == this.original && item.getBlockDefinition() == this.block && Objects.equals(item.getTag(), this.tag)) {
                return item;
            }
            return item.toBuilder().definition(this.original).blockDefinition(this.block).tag(this.tag).build();
        }
    }
}
