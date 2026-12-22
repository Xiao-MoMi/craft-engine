package net.momirealms.craftengine.bedrock.geyser.item;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.momirealms.craftengine.bedrock.geyser.glyph.GeyserGlyphData;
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
import org.geysermc.geyser.item.Items;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.util.InventoryUtils;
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
    private final Int2ObjectOpenHashMap<GeyserItemReplacement> originals = new Int2ObjectOpenHashMap<>();
    private int selectedSlot;
    private String dimension;

    GeyserSelectedItemHandler(GeyserPlayer player, GeyserItemRuntime runtime) {
        this.player = player;
        this.session = player.session();
        this.runtime = runtime;
        this.heads = runtime.heads();
        this.selectedSlot = this.session.getPlayerInventory().getHeldItemSlot();
    }

    static GeyserSelectedItemHandler install(GeyserPlayer player, GeyserItemRuntime runtime, boolean usesDimension) {
        GeyserSelectedItemHandler handler = new GeyserSelectedItemHandler(player, runtime);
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
        GeyserItemReplacement replacement = this.originals.get(netId);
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
        if (this.player.isClosed()) {
            return;
        }
        PlayerInventory inventory = this.session.getPlayerInventory();
        int selected = inventory.getHeldItemSlot();
        if (selected != this.selectedSlot) {
            this.refreshSelection(inventory, this.selectedSlot);
            this.refreshSelection(inventory, selected);
            this.selectedSlot = selected;
        }
    }

    private void refreshSelection(PlayerInventory inventory, int slot) {
        int index = inventory.getOffsetForHotbar(slot);
        GeyserItemStack stack = inventory.getItem(index);
        if (this.runtime.needsSelectionRefresh(stack) || (this.heads.hasHeldFallbacks() && stack.getJavaId() == Items.PLAYER_HEAD.javaId())) {
            this.dirtySlots().player |= 1L << index;
        }
    }

    public void restoreEquipment(MobEquipmentPacket equipment) {
        ItemData item = equipment.getItem();
        equipment.setItem(equipment.getContainerId() == ContainerId.INVENTORY
                ? this.restoreHeld(item, equipment.getHotbarSlot()) : this.restoreAction(item, null));
    }

    @Nullable
    private ItemData restoreHeld(@Nullable ItemData item, int slot) {
        item = this.heads.restore(item);
        if (item == null || this.originals.isEmpty() || slot < 0 || slot >= 9) {
            return item;
        }
        // 切栏和使用可能在同一 tick 到达。即使客户端没带网络 ID，也只能使用指定槽位的记录。
        PlayerInventory inventory = this.session.getPlayerInventory();
        GeyserItemStack stack = inventory.getItem(inventory.getOffsetForHotbar(slot));
        GeyserItemReplacement replacement = this.originals.get(stack.getNetId());
        return replacement == null ? item : replacement.restoreHeld(this.runtime, stack, item);
    }

    public void restoreTransaction(InventoryTransactionPacket transaction) {
        transaction.setItemInHand(this.restoreHeld(transaction.getItemInHand(), transaction.getHotbarSlot()));
        this.restoreActions(transaction.getActions());
    }

    public void restorePlayerInput(PlayerAuthInputPacket input) {
        if (input.getItemStackRequest() != null && !this.player.tooltipStyles().isEmpty()) {
            this.restoreRequest(input.getItemStackRequest());
        }
        ItemUseTransaction transaction = input.getItemUseTransaction();
        if (transaction != null) {
            transaction.setItemInHand(this.restoreHeld(transaction.getItemInHand(), transaction.getHotbarSlot()));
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
            ItemData from = this.restoreAction(action.getFromItem(), index);
            ItemData to = this.restoreAction(action.getToItem(), index);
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
        StackIndex index = contents.size() > 1 && (this.runtime.hasTints() || !this.player.tooltipStyles().isEmpty() || this.player.itemGlyphs() != null) ? new StackIndex() : null;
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
            equipment.setItem(this.renderEquipment(equipment.getItem(), own && mainHand, stack, own));
        }
    }

    public void onAddPlayer(GeyserPacketEvent<AddPlayerPacket> event) {
        AddPlayerPacket packet = event.packet();
        Entity entity = this.session.getEntityCache().getEntityByGeyserId(packet.getRuntimeEntityId());
        if (entity instanceof LivingEntity living) {
            packet.setHand(this.renderEquipment(packet.getHand(), false, living.getMainHandItem(), false));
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
        if (item == null || item.getNetId() <= 0) {
            return helmet ? this.heads.equipped(item) : item;
        }
        GeyserGlyphData glyphs = this.player.itemGlyphs();
        if (glyphs != null && !GeyserTooltipImages.mayNeedGlyphSource(item, glyphs)) {
            glyphs = null;
        }
        boolean tooltip = glyphs != null || !this.player.tooltipStyles().isEmpty();
        if (helmet && !tooltip) {
            return this.heads.equipped(item);
        }
        GeyserItemTints tints = this.runtime.tints(item);
        boolean cursor = container == ContainerId.UI && slot == 0;
        boolean offhand = container == ContainerId.OFFHAND && slot == 0 && this.heads.isHeldHead(item);
        boolean head = offhand || (openContainer || container == ContainerId.INVENTORY || cursor) && this.heads.isSlotHead(item);
        boolean selected = container == ContainerId.INVENTORY && slot == this.session.getPlayerInventory().getHeldItemSlot()
                && (head || this.runtime.hasSelected(item));
        if (!head && !selected && tints == GeyserItemTints.DEFAULT && !tooltip) {
            return item;
        }
        GeyserItemStack stack = this.findStack(item.getNetId(), container, slot, index);
        if (stack != null) {
            View view = offhand ? View.OFFHAND : (head ? View.HEAD : View.INVENTORY);
            item = this.render(
                    item,
                    selected,
                    stack,
                    tints,
                    view,
                    glyphs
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
        // 单独启用提示框时，客户端已预测普通物品的移动，只需刷新可能有样式或图标的栈。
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
        if (stack.isEmpty()) {
            return false;
        }
        Map<String, String> styles = this.player.tooltipStyles();
        if (!styles.isEmpty() && GeyserTooltipStyles.prefix(stack, styles) != null) {
            return true;
        }
        DataComponents patch = stack.getComponents();
        return this.player.itemGlyphs() != null && patch != null
                && (patch.contains(DataComponentTypes.CUSTOM_NAME) || patch.contains(DataComponentTypes.ITEM_NAME) || patch.contains(DataComponentTypes.LORE));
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

    private ItemData renderEquipment(ItemData item, boolean selected, GeyserItemStack stack, boolean own) {
        if (item == null || stack.isEmpty()) {
            return item;
        }
        return this.render(
                item,
                selected,
                stack,
                this.runtime.tints(item),
                own ? View.EQUIPMENT : View.REMOTE,
                null
        );
    }

    private enum View {
        EQUIPMENT, REMOTE, INVENTORY, HEAD, OFFHAND
    }

    private ItemData render(
            ItemData item,
            boolean selected,
            GeyserItemStack stack,
            GeyserItemTints tints,
            View view,
            @Nullable GeyserGlyphData glyphs
    ) {
        Map<String, String> styles = this.player.tooltipStyles();
        boolean equipment = view == View.EQUIPMENT || view == View.REMOTE;
        String prefix = !equipment && !styles.isEmpty() ? GeyserTooltipStyles.prefix(stack, styles) : null;
        boolean head = view == View.HEAD || view == View.OFFHAND || equipment && this.heads.isHeldHead(item);
        if (equipment && selected && !head) {
            selected = this.runtime.hasSelected(item);
        }
        if (!head && !selected && prefix == null && glyphs == null && tints == GeyserItemTints.DEFAULT) {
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
        if (head) {
            ItemDefinition display = this.heads.display(
                    item.getDefinition(),
                    this.player,
                    this.runtime,
                    stack,
                    components,
                    selected,
                    equipment || view == View.OFFHAND
            );
            if (display != null && display != item.getDefinition()) {
                target = replaceDefinition(item, display, null);
            }
        } else if (selected) {
            ItemData selectedItem = this.runtime.selected(stack);
            if (selectedItem.getDefinition() != item.getDefinition()) {
                tints = this.runtime.tints(selectedItem);
            }
            if (selectedItem.getDefinition() != item.getDefinition() || selectedItem.getBlockDefinition() != item.getBlockDefinition()) {
                target = replaceDefinition(item, selectedItem.getDefinition(), selectedItem.getBlockDefinition());
            }
        }
        if (tints != GeyserItemTints.DEFAULT) {
            target = tints.render(components == null ? stack::getComponent : components::get, target);
        }
        // 铁砧将输入栏的物品名直接用于重命名，保留 Geyser 发送的原名。
        if ((prefix != null || glyphs != null) && !(this.session.getOpenInventory() instanceof AnvilContainer anvil && anvil.getInput() == stack)) {
            if (prefix != null) {
                target = GeyserTooltipStyles.apply(target, stack, prefix, this.player);
            }
            if (glyphs != null) {
                target = GeyserTooltipImages.applyGlyphs(target, stack, glyphs, this.session.locale());
            }
        }
        int netId = item.getNetId();
        if (netId <= 0 || view == View.REMOTE || (equipment && this.originals.containsKey(netId) && (!styles.isEmpty() || this.player.itemGlyphs() != null))) {
            return target;
        }
        if (target == item && ((!head && !selected) || GeyserTooltipStyles.marked(item))) {
            return item;
        }
        GeyserItemReplacement last = this.originals.get(netId);
        GeyserItemReplacement replacement = GeyserItemReplacement.capture(stack, item, target, selected, last);
        if (replacement == last) {
            return target;
        }
        if (replacement == null) {
            this.originals.remove(netId);
        } else {
            this.originals.put(netId, replacement);
            if (this.pending == null && this.overCapacity()) {
                this.dirtySlots();
            }
        }
        return target;
    }

    @Nullable
    private ItemData restoreAction(@Nullable ItemData item, @Nullable StackIndex index) {
        item = this.heads.restore(item);
        if (item == null || this.originals.isEmpty()) {
            return item;
        }
        int netId = item.getNetId();
        if (netId > 0) {
            GeyserItemReplacement replacement = this.originals.get(netId);
            if (replacement == null || !replacement.matches(item)) {
                return item;
            }
            if (!replacement.belongsTo(this.findStack(netId, index))) {
                this.originals.remove(netId);
                return item;
            }
            return replacement.restore(item);
        }
        GeyserGlyphData glyphs = this.player.itemGlyphs();
        if (!this.heads.isSlotReplacement(item) && !this.runtime.hasSelected(item) && this.runtime.tints(item) == GeyserItemTints.DEFAULT
                && !GeyserTooltipStyles.marked(item) && (glyphs == null || !GeyserTooltipImages.mayNeedGlyphs(item, glyphs))) {
            return item;
        }
        StackIndex live = index == null ? new StackIndex() : index;
        ObjectIterator<Int2ObjectMap.Entry<GeyserItemReplacement>> iterator = this.originals.int2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Int2ObjectMap.Entry<GeyserItemReplacement> entry = iterator.next();
            GeyserItemReplacement candidate = entry.getValue();
            if (candidate.matches(item) && candidate.belongsTo(this.findStack(entry.getIntKey(), live))) {
                return candidate.restore(item);
            }
        }
        return item;
    }

    private static ItemData replaceDefinition(ItemData item, ItemDefinition definition, @Nullable BlockDefinition block) {
        return item.toBuilder().definition(definition).blockDefinition(block).build();
    }
}
