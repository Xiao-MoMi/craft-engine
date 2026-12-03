package net.momirealms.craftengine.bukkit.block;

import net.momirealms.craftengine.core.block.BlockShape;
import net.momirealms.craftengine.core.block.BlockStateWrapper;
import net.momirealms.craftengine.core.block.setting.BlockSettings;
import net.momirealms.craftengine.core.block.setting.BlockShapeSetting;
import net.momirealms.craftengine.core.world.collision.AABB;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.VoxelShapeProxy;
import org.jetbrains.annotations.Nullable;

public final class BukkitBlockShape implements BlockShape {
    public static final BukkitBlockShape STONE = new BukkitBlockShape(BlocksProxy.STONE$defaultState, null);
    private final Object rawBlockState;
    private final Object collision;
    private final Object support;
    private final boolean customCollision;
    private final boolean customSupport;

    public BukkitBlockShape(Object rawBlockState, @Nullable Object supportBlockState) {
        this(rawBlockState, rawBlockState, supportBlockState == null ? rawBlockState : supportBlockState);
    }

    private BukkitBlockShape(Object visualState, Object collision, Object support) {
        this.rawBlockState = visualState;
        this.collision = collision;
        this.support = support;
        this.customCollision = VoxelShapeProxy.CLASS.isInstance(collision);
        this.customSupport = VoxelShapeProxy.CLASS.isInstance(support);
    }

    static BukkitBlockShape fromSettings(BukkitBlockManager manager, Object visualState, BlockSettings settings) {
        return new BukkitBlockShape(
                visualState,
                resolve(manager, visualState, settings.collisionShape()),
                resolve(manager, visualState, settings.supportShape())
        );
    }

    private static Object resolve(BukkitBlockManager manager, Object visualState, @Nullable BlockShapeSetting setting) {
        if (setting == null) {
            return visualState;
        }
        if (setting instanceof BlockShapeSetting.Vanilla vanilla) {
            BlockStateWrapper state = manager.createVanillaBlockState(vanilla.state());
            if (state == null || state.isCustom()) {
                throw new IllegalArgumentException("Invalid vanilla block state: " + vanilla.state());
            }
            return state.minecraftState();
        }
        Object shape = ShapesProxy.INSTANCE.empty();
        for (AABB box : ((BlockShapeSetting.Boxes) setting).boxes()) {
            Object part = BlockProxy.INSTANCE.box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
            shape = ShapesProxy.INSTANCE.or(shape, part);
        }
        return shape;
    }

    @Override
    public Object getShape(Object thisObj, Object blockState, Object level, Object blockPos, Object collisionContext) {
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getShape(this.rawBlockState, level, blockPos, collisionContext);
    }

    @Override
    public Object getCollisionShape(Object thisObj, Object blockState, Object level, Object blockPos, Object collisionContext) {
        if (this.customCollision) {
            return this.collision;
        }
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getCollisionShape(this.collision, level, blockPos, collisionContext);
    }

    @Override
    public Object getSupportShape(Object thisObj, Object blockState, Object level, Object blockPos) {
        if (this.customSupport) {
            return this.support;
        }
        return BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.getBlockSupportShape(this.support, level, blockPos);
    }
}
