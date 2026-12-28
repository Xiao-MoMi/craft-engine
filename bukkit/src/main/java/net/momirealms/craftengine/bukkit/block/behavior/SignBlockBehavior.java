package net.momirealms.craftengine.bukkit.block.behavior;

import net.momirealms.antigrieflib.AntiGriefLib;
import net.momirealms.antigrieflib.Flag;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.BukkitBlockManager;
import net.momirealms.craftengine.bukkit.block.entity.SignBlockEntityController;
import net.momirealms.craftengine.bukkit.block.entity.SignEditor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.SegmentedAngle;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.AbilitiesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.player.PlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.CollisionContextProxy;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

public final class SignBlockBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final BlockBehaviorFactory<SignBlockBehavior> FACTORY = (block, section) -> new SignBlockBehavior(block, section, false);
    public static final BlockBehaviorFactory<SignBlockBehavior> HANGING_FACTORY = (block, section) -> new SignBlockBehavior(block, section, true);
    private static final String[] FRONT_TEXT_POSITION = ConfigKeys.of("front_text_position");
    private static final String[] BACK_TEXT_POSITION = ConfigKeys.of("back_text_position");
    private static final String[] TEXT_SCALE = ConfigKeys.of("text_scale");
    private static final SegmentedAngle ROTATION = new SegmentedAngle(16);
    private static final Key ALL_HANGING_SIGNS = Key.minecraft("all_hanging_signs");
    private static final Key WALL_HANGING_SIGNS = Key.minecraft("wall_hanging_signs");
    private static final Key HANGING_SIGNS = Key.minecraft("hanging_signs");
    private static final float WALL_OFFSET = 7.0f / 16.0f;
    private final boolean hanging;
    private final Property<Direction> facing;
    private final Property<Integer> rotation;
    private final Property<Boolean> attached;
    public final Vector3f frontTextPosition;
    public final Vector3f backTextPosition;
    public final Vector3f textScale;
    private int controllerId;

    private SignBlockBehavior(BlockDefinition block, ConfigSection section, boolean hanging) {
        super(block);
        this.hanging = hanging;
        boolean wall = block.hasProperty("facing");
        this.facing = wall ? BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class) : null;
        this.rotation = wall ? null : BlockBehaviorFactory.getProperty(section.path(), block, "rotation", Integer.class);
        this.attached = hanging && !wall ? BlockBehaviorFactory.getProperty(section.path(), block, "attached", Boolean.class) : null;
        float y = hanging ? -0.20765625f : (wall ? 1.0f / 48.0f : 1.0f / 3.0f);
        float z = wall && !hanging ? -WALL_OFFSET : 0.0f;
        float depth = hanging ? 0.073f : 0.046666667f;
        this.frontTextPosition = section.getVector3f(FRONT_TEXT_POSITION, new Vector3f(0.0f, y, z + depth));
        this.backTextPosition = section.getVector3f(BACK_TEXT_POSITION, new Vector3f(0.0f, y, z - depth));
        // 文本展示实体行高为 10 像素，悬挂告示牌行高为 9 像素。
        this.textScale = section.getVector3f(TEXT_SCALE, hanging ? new Vector3f(0.5625f, 0.50625f, 0.5625f) : new Vector3f(5.0f / 12.0f));
    }

    @Override
    public void initControllerId(int id) {
        this.controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity blockEntity) {
        return new SignBlockEntityController(blockEntity, this);
    }

    public boolean hanging() {
        return this.hanging;
    }

    public float yaw(ImmutableBlockState state) {
        return this.facing != null ? Direction.getYaw(state.get(this.facing)) : ROTATION.toDegrees(state.get(this.rotation));
    }

    @Nullable
    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Object level = context.getLevel().minecraftWorld();
        BlockPos pos = context.getClickedPos();
        if (this.facing != null) {
            Object blockPos = LocationUtils.toBlockPos(pos);
            for (Direction direction : context.getNearestLookingDirections()) {
                if (direction.axis().isVertical() || (this.hanging && direction.axis() == context.getClickedFace().axis())) {
                    continue;
                }
                ImmutableBlockState candidate = state.with(this.facing, direction.opposite());
                if (this.canSurvive(candidate, level, blockPos)) {
                    return candidate;
                }
            }
            return null;
        }
        if (this.hanging) {
            Direction facing = context.getHorizontalDirection().opposite();
            Object above = LocationUtils.toBlockPos(pos.above());
            Object support = BlockGetterProxy.INSTANCE.getBlockState(level, above);
            // 双链沿方块轴对齐，单点悬挂保留玩家的 16 向旋转。
            boolean attached = context.isSecondaryUseActive();
            if (!attached && !isAlignedHangingSign(support, facing, false)) {
                Object collision = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getCollisionShape(support, level, above, CollisionContextProxy.INSTANCE.empty());
                attached = !BlockProxy.INSTANCE.isFaceFull(collision, DirectionProxy.DOWN);
            }
            state = state.with(this.attached, attached);
            if (!attached) {
                state = state.with(this.rotation, ROTATION.fromDirection(facing));
            }
        }
        return state;
    }

    @Override
    public boolean canSurvive(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        return state != null && this.canSurvive(state, args[1], args[2]);
    }

    private boolean canSurvive(ImmutableBlockState state, Object level, Object blockPos) {
        if (this.hanging && this.facing != null) {
            Direction facing = state.get(this.facing);
            BlockPos pos = LocationUtils.fromBlockPos(blockPos);
            return canAttachTo(level, pos, facing, facing.clockWise()) || canAttachTo(level, pos, facing, facing.counterClockWise());
        }
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.canSurvive(state.visualBlockState().minecraftState(), level, blockPos);
    }

    private static boolean canAttachTo(Object level, BlockPos pos, Direction facing, Direction side) {
        Object neighbor = LocationUtils.toBlockPos(pos.x() + side.stepX(), pos.y(), pos.z() + side.stepZ());
        Object support = BlockGetterProxy.INSTANCE.getBlockState(level, neighbor);
        return isAlignedHangingSign(support, facing, true)
                || BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isFaceSturdy(support, level, neighbor, DirectionUtils.toNMSDirection(side.opposite()), SupportTypeProxy.FULL);
    }

    private static boolean isAlignedHangingSign(Object support, Direction facing, boolean wallOnly) {
        ImmutableBlockState custom = BlockStateUtils.getNullableCustomBlockState(support);
        BlockStateWrapper visual = custom == null ? BlockStateUtils.toBlockStateWrapper(support) : custom.visualBlockState();
        if (visual == null || !visual.hasTag(wallOnly ? WALL_HANGING_SIGNS : ALL_HANGING_SIGNS)) {
            return false;
        }
        if (visual.hasProperty("facing")) {
            return DirectionUtils.fromNMSDirection(visual.getProperty("facing")).axis() == facing.axis();
        }
        return ROTATION.isSameAxis(visual.getProperty("rotation"), ROTATION.fromDirection(facing));
    }

    @Override
    public Object updateShape(Object thisBlock, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[0]);
        if (state == null) {
            return args[0];
        }
        Direction neighbor = DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        boolean checkSupport;
        if (this.facing == null) {
            checkSupport = neighbor == (this.hanging ? Direction.UP : Direction.DOWN);
        } else {
            Direction facing = state.get(this.facing);
            checkSupport = this.hanging ? neighbor.axis() == facing.clockWise().axis() : neighbor == facing.opposite();
        }
        if (checkSupport && !this.canSurvive(state, args[updateShape$level], args[updateShape$blockPos])) {
            return BlocksProxy.AIR$defaultState;
        }
        return args[0];
    }

    @Override
    public void placeMultiState(Object thisBlock, Object[] args) {
        if (!ServerPlayerProxy.CLASS.isInstance(args[3])) {
            return;
        }
        BukkitServerPlayer player = BukkitAdaptor.adapt(ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]));
        if (player == null) {
            return;
        }
        BlockPos pos = LocationUtils.fromBlockPos(args[1]);
        BlockEntity blockEntity = player.world().storageWorld().getBlockEntityAtIfLoaded(pos);
        if (blockEntity == null || blockEntity.blockState.owner().value() != super.blockDefinition) {
            return;
        }
        BukkitCraftEngine.instance().scheduler().platform().runDelayed(() -> {
            if (canEdit(player, blockEntity)) {
                this.openEditor(player, blockEntity, true);
            }
        }, null, player.platformPlayer());
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (this.hanging) {
            Direction facing = this.facing == null ? null : state.get(this.facing);
            if (Orientation.canChain(facing, context.getClickedFace()) && isHangingSignItem(context.getItem())) {
                return InteractionResult.PASS;
            }
        }
        return InteractionResult.TRY_EMPTY_HAND;
    }

    private static boolean isHangingSignItem(Item item) {
        if (item.isEmpty()) {
            return false;
        }
        if (item.hasVanillaTag(HANGING_SIGNS)) {
            return true;
        }
        ItemBehavior behavior = item.getBehavior().orElse(null);
        BlockItem blockItem = behavior == null ? null : behavior.getFirst(BlockItem.class);
        if (blockItem == null) {
            return false;
        }
        BlockDefinition block = BukkitBlockManager.instance().blockById(blockItem.block()).orElse(null);
        SignBlockBehavior sign = block == null ? null : block.defaultState().behavior().getFirst(SignBlockBehavior.class);
        return sign != null && sign.hanging();
    }

    @Override
    public InteractionResult useWithoutItem(UseOnContext context, ImmutableBlockState state) {
        if (!(context.getPlayer() instanceof BukkitServerPlayer player)) {
            return InteractionResult.PASS;
        }
        BlockPos pos = context.getClickedPos();
        BlockEntity blockEntity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        if (blockEntity != null && canEdit(player, blockEntity)) {
            double dx = player.x() - (pos.x() + 0.5);
            double dz = player.z() - (pos.z() + 0.5);
            boolean wall = this.facing != null && !this.hanging;
            this.openEditor(player, blockEntity, Orientation.isFront(this.yaw(state), wall, dx, dz));
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    public static boolean canEdit(BukkitServerPlayer player, BlockEntity blockEntity) {
        if (!player.isOnline() || !blockEntity.isValid() || player.world().storageWorld() != blockEntity.world) {
            return false;
        }
        if (!AbilitiesProxy.INSTANCE.isMayBuild(PlayerProxy.INSTANCE.getAbilities(player.minecraftPlayer()))) {
            return false;
        }
        Player editor = player.platformPlayer();
        BlockPos pos = blockEntity.pos;
        Location location = new Location(editor.getWorld(), pos.x(), pos.y(), pos.z());
        AntiGriefLib protection = BukkitCraftEngine.instance().antiGriefProvider();
        return protection.test(editor, Flag.INTERACT, location) && protection.test(editor, Flag.PLACE, location);
    }

    private void openEditor(BukkitServerPlayer player, BlockEntity blockEntity, boolean front) {
        SignBlockEntityController controller = blockEntity.controller.getAt(SignBlockEntityController.class, this.controllerId);
        if (controller != null) {
            SignEditor.open(player, controller, front);
        }
    }

    static final class Orientation {
        private Orientation() {
        }

        static boolean canChain(@Nullable Direction facing, Direction face) {
            return facing == null ? face == Direction.DOWN : face.axis() != facing.axis();
        }

        static boolean isFront(float yaw, boolean wall, double dx, double dz) {
            // 仅普通墙牌偏离方块中心，沿牌面法线向支撑面平移 7/16 格。
            double radians = Math.toRadians(yaw);
            double distance = dz * Math.cos(radians) - dx * Math.sin(radians);
            return distance >= (wall ? -WALL_OFFSET : 0.0) - 1.0e-12;
        }
    }
}
