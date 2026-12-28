package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.antigrieflib.Flag;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.entity.ShelfBlockEntityController;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.event.CraftEventFactoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.ContainerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.SignalGetterProxy;
import org.bukkit.Location;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.jetbrains.annotations.Nullable;

import static net.momirealms.craftengine.bukkit.block.entity.ShelfBlockEntityController.SLOT_COUNT;

public final class ShelfBlockBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final BlockBehaviorFactory<ShelfBlockBehavior> FACTORY = ShelfBlockBehavior::new;
    private static final int MAX_SHELVES = 3;
    private static final String UNCONNECTED = "unconnected";
    private static final String LEFT = "left";
    private static final String CENTER = "center";
    private static final String RIGHT = "right";
    private static final Key PLACE_ITEM = Key.minecraft("block.shelf.place_item");
    private static final Key TAKE_ITEM = Key.minecraft("block.shelf.take_item");
    private static final Key SINGLE_SWAP = Key.minecraft("block.shelf.single_swap");
    private static final Key MULTI_SWAP = Key.minecraft("block.shelf.multi_swap");
    private static final Key ACTIVATE = Key.minecraft("block.shelf.activate");
    private static final Key DEACTIVATE = Key.minecraft("block.shelf.deactivate");
    private final Property<Direction> facing;
    private final Property<Boolean> powered;
    private final Property<String> sideChain;
    private int controllerId;

    private ShelfBlockBehavior(BlockDefinition block, ConfigSection section) {
        super(block);
        this.facing = BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class);
        this.powered = BlockBehaviorFactory.getProperty(section.path(), block, "powered", Boolean.class);
        this.sideChain = BlockBehaviorFactory.getProperty(section.path(), block, "side_chain", String.class);
    }

    @Override
    public void initControllerId(int id) {
        this.controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity blockEntity) {
        return new ShelfBlockEntityController(blockEntity);
    }

    @Nullable
    private ShelfBlockEntityController controller(CEWorld world, BlockPos pos) {
        BlockEntity entity = world.getBlockEntityAtIfLoaded(pos, false);
        return entity == null ? null : entity.controller.getAt(ShelfBlockEntityController.class, this.controllerId);
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld();
        boolean powered = SignalGetterProxy.INSTANCE.hasNeighborSignal(level, LocationUtils.toBlockPos(context.getClickedPos()));
        return state.with(this.powered, powered).with(this.sideChain, UNCONNECTED);
    }

    @Override
    public void neighborChanged(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (state == null) {
            return;
        }
        Object level = args[1];
        Object pos = args[2];
        boolean powered = SignalGetterProxy.INSTANCE.hasNeighborSignal(level, pos);
        if (powered == state.get(this.powered)) {
            return;
        }
        int oldCurrent = powered ? 0 : 15;
        int newCurrent = powered ? 15 : 0;
        BlockRedstoneEvent event = VersionHelper.hasPaperPatch
                ? CraftEventFactoryProxy.INSTANCE.callRedstoneChange$0(level, pos, oldCurrent, newCurrent)
                : CraftEventFactoryProxy.INSTANCE.callRedstoneChange$1(level, pos, oldCurrent, newCurrent);
        if ((event.getNewCurrent() > 0) != powered || BlockGetterProxy.INSTANCE.getBlockState(level, pos) != args[0]) {
            return;
        }
        ImmutableBlockState next = state.with(this.powered, powered).with(this.sideChain, UNCONNECTED);
        if (LevelWriterProxy.INSTANCE.setBlock(level, pos, next.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL)) {
            BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(level)).playBlockSound(Vec3d.atCenterOf(LocationUtils.fromBlockPos(pos)), powered ? ACTIVATE : DEACTIVATE, 1, 1);
        }
    }

    @Override
    public void onPlace(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (state == null || BlockGetterProxy.INSTANCE.getBlockState(args[1], args[2]) != args[0]) {
            return;
        }
        // 同一个 CE 方块切换状态不会触发移除回调。断电或转向时先按旧朝向断开，链段和含水变化则保留连接。
        ImmutableBlockState old = BlockStateUtils.getNullableCustomBlockState(args[3]);
        boolean powered = state.get(this.powered);
        if (old != null && old.owner() == state.owner() && old.get(this.powered)) {
            if (powered && old.get(this.facing) == state.get(this.facing)) {
                return;
            }
            this.disconnect(args[1], args[2], old);
        }
        if (!powered) {
            return;
        }
        CEWorld world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[1])).storageWorld();
        Shelf shelf = new Shelf(LocationUtils.fromBlockPos(args[2]), state, this);
        Shelf left = shelf.neighbor(world, true);
        Shelf right = shelf.neighbor(world, false);
        // 先接左边的整组，再尝试右边，不拆分已有链。
        int leftSize = left == null ? 0 : left.joinableSize(world, true);
        int rightSize = right == null ? 0 : right.joinableSize(world, false);
        boolean joinLeft = leftSize > 0;
        boolean joinRight = rightSize > 0 && leftSize + rightSize + 1 <= MAX_SHELVES;
        if (joinLeft) {
            left.setLinks(args[1], leftSize == 2, true);
        }
        if (joinRight) {
            right.setLinks(args[1], true, rightSize == 2);
        }
        shelf.setLinks(args[1], joinLeft, joinRight);
    }

    @Override
    public void affectNeighborsAfterRemoval(Object thisBlock, Object[] args) {
        ImmutableBlockState old = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (old == null) {
            return;
        }
        Object level = args[1];
        ImmutableBlockState next = BlockStateUtils.getNullableCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level, args[2]));
        if (next != null && next.owner() == old.owner()) {
            return;
        }
        if (old.get(this.powered)) {
            this.disconnect(level, args[2], old);
        }
        LevelProxy.INSTANCE.updateNeighbourForOutputSignal(level, args[2], thisBlock);
    }

    private void disconnect(Object level, Object pos, ImmutableBlockState old) {
        if (UNCONNECTED.equals(old.get(this.sideChain))) {
            return;
        }
        CEWorld world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(level)).storageWorld();
        Shelf shelf = new Shelf(LocationUtils.fromBlockPos(pos), old, this);
        if (shelf.links(true)) {
            Shelf left = shelf.neighbor(world, true);
            if (left != null && left.links(false)) {
                left.setLinks(level, left.links(true), false);
            }
        }
        if (shelf.links(false)) {
            Shelf right = shelf.neighbor(world, false);
            if (right != null && right.links(true)) {
                right.setLinks(level, false, right.links(false));
            }
        }
    }

    @Nullable
    private static ShelfBlockBehavior poweredBehavior(@Nullable ImmutableBlockState state, Direction facing) {
        if (state == null || state.isEmpty()) {
            return null;
        }
        ShelfBlockBehavior behavior = state.behavior().getFirst(ShelfBlockBehavior.class);
        return behavior != null && state.get(behavior.powered) && state.get(behavior.facing) == facing ? behavior : null;
    }

    private record Shelf(BlockPos pos, ImmutableBlockState state, ShelfBlockBehavior behavior) {
        @Nullable
        Shelf neighbor(CEWorld world, boolean left) {
            Direction facing = this.state.get(this.behavior.facing);
            BlockPos target = this.pos.relative(left ? facing.clockWise() : facing.counterClockWise());
            ImmutableBlockState other = world.getBlockStateAtIfLoaded(target);
            ShelfBlockBehavior match = poweredBehavior(other, facing);
            return match == null ? null : new Shelf(target, other, match);
        }

        boolean links(boolean left) {
            String part = this.state.get(this.behavior.sideChain);
            return CENTER.equals(part) || (left ? RIGHT : LEFT).equals(part);
        }

        int joinableSize(CEWorld world, boolean left) {
            if (this.links(!left)) {
                return 0;
            }
            if (!this.links(left)) {
                return 1;
            }
            Shelf end = this.neighbor(world, left);
            return end != null && end.links(!left) && !end.links(left) ? 2 : 0;
        }

        void setLinks(Object level, boolean left, boolean right) {
            String part = left ? (right ? CENTER : RIGHT) : (right ? LEFT : UNCONNECTED);
            if (part.equals(this.state.get(this.behavior.sideChain))) {
                return;
            }
            Object pos = LocationUtils.toBlockPos(this.pos);
            if (BlockGetterProxy.INSTANCE.getBlockState(level, pos) == this.state.customBlockState().minecraftState()) {
                ImmutableBlockState next = this.state.with(this.behavior.sideChain, part);
                LevelWriterProxy.INSTANCE.setBlock(level, pos, next.customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL);
            }
        }
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        Direction facing = state.get(this.facing);
        if (context.getHand() != InteractionHand.MAIN_HAND || context.getClickedFace() != facing || !(context.getPlayer() instanceof BukkitServerPlayer player)) {
            return InteractionResult.PASS;
        }
        BlockPos pos = context.getClickedPos();
        CEWorld world = context.getLevel().storageWorld();
        if (state.get(this.powered)) {
            return this.swapHotbar(player, world, new Shelf(pos, state, this));
        }
        ShelfBlockEntityController shelf = this.controller(world, pos);
        if (shelf == null || !canAccess(player, pos)) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        int slot = hitSlot(facing, pos, context.getClickedLocation());
        Item old = shelf.item(slot);
        Item held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (held.isEmpty() && old.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (player.canInstabuild() && old.isEmpty()) {
            shelf.setItem(slot, held.copy());
        } else {
            shelf.setItem(slot, held);
            player.setItemInHand(InteractionHand.MAIN_HAND, old);
            ContainerProxy.INSTANCE.setChanged(PlayerProxy.INSTANCE.getInventory(player.minecraftPlayer()));
        }
        sync(shelf);
        player.swingHand(InteractionHand.MAIN_HAND);
        Key sound = old.isEmpty() ? PLACE_ITEM : (held.isEmpty() ? TAKE_ITEM : SINGLE_SWAP);
        world.world.playBlockSound(Vec3d.atCenterOf(pos), sound, 1, 1);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    private InteractionResult swapHotbar(BukkitServerPlayer player, CEWorld world, Shelf clicked) {
        Shelf current = clicked;
        int offset = 0;
        while (current.links(true)) {
            current = current.neighbor(world, true);
            offset++;
            if (current == null || !current.links(false) || offset >= MAX_SHELVES) {
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }
        // 先验证整条链及所有容器权限，确保交换过程中不会只修改部分快捷栏。
        ShelfBlockEntityController[] shelves = new ShelfBlockEntityController[MAX_SHELVES];
        int size = 0;
        while (true) {
            ShelfBlockEntityController shelf = current.behavior.controller(world, current.pos);
            if (shelf == null || !canAccess(player, current.pos)) {
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            shelves[size++] = shelf;
            if (!current.links(false)) {
                break;
            }
            current = current.neighbor(world, false);
            if (current == null || !current.links(true) || size >= MAX_SHELVES) {
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
        }
        Object inventory = PlayerProxy.INSTANCE.getInventory(player.minecraftPlayer());
        int index = hotbarStart(size);
        int changed = 0;
        for (int i = 0; i < size; i++) {
            ShelfBlockEntityController shelf = shelves[i];
            for (int slot = 0; slot < SLOT_COUNT; slot++, index++) {
                Item old = shelf.item(slot);
                Item held = ItemStackUtils.wrap(ContainerProxy.INSTANCE.getItem(inventory, index));
                if (!held.isEmpty() || !old.isEmpty()) {
                    shelf.setItem(slot, held);
                    ContainerProxy.INSTANCE.setItem(inventory, index, old.minecraftItem());
                    changed |= 1 << i;
                }
            }
        }
        if (changed != 0) {
            ContainerProxy.INSTANCE.setChanged(inventory);
            for (int i = 0; i < size; i++) {
                if ((changed & (1 << i)) != 0) {
                    sync(shelves[i]);
                }
            }
            player.swingHand(InteractionHand.MAIN_HAND);
            world.world.playBlockSound(Vec3d.atCenterOf(clicked.pos), MULTI_SWAP, 1, 1);
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    private static boolean canAccess(BukkitServerPlayer player, BlockPos pos) {
        Location location = new Location(player.platformPlayer().getWorld(), pos.x, pos.y, pos.z);
        return BukkitCraftEngine.instance().antiGriefProvider().test(player.platformPlayer(), Flag.OPEN_CONTAINER, location);
    }

    private static void sync(ShelfBlockEntityController shelf) {
        shelf.sync();
        BlockEntity entity = shelf.blockEntity();
        Object block = BlockStateUtils.getBlockOwner(entity.blockState.customBlockState().minecraftState());
        LevelProxy.INSTANCE.updateNeighbourForOutputSignal(entity.world.world.minecraftWorld(), LocationUtils.toBlockPos(entity.pos), block);
    }

    @Override
    public boolean hasAnalogOutputSignal(Object thisBlock, Object[] args) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (state == null || args[3] != DirectionUtils.toNMSDirection(state.get(this.facing).opposite())) {
            return 0;
        }
        CEWorld world = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[1])).storageWorld();
        ShelfBlockEntityController shelf = this.controller(world, LocationUtils.fromBlockPos(args[2]));
        return shelf == null ? 0 : signal(!shelf.item(0).isEmpty(), !shelf.item(1).isEmpty(), !shelf.item(2).isEmpty());
    }

    static int signal(boolean left, boolean center, boolean right) {
        return (left ? 1 : 0) | (center ? 2 : 0) | (right ? 4 : 0);
    }

    static int hotbarStart(int shelfCount) {
        return 9 - shelfCount * SLOT_COUNT;
    }

    static int hitSlot(Direction facing, BlockPos pos, Vec3d hit) {
        double x = hit.x - pos.x;
        double z = hit.z - pos.z;
        float localX = switch (facing) {
            case NORTH -> (float) (1 - x);
            case SOUTH -> (float) x;
            case EAST -> (float) (1 - z);
            case WEST -> (float) z;
            default -> throw new IllegalArgumentException("Shelves must face horizontally");
        };
        return Math.clamp((int) (localX * 16 / (16f / SLOT_COUNT)), 0, SLOT_COUNT - 1);
    }
}
